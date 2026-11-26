package com.focustelehealth.app.sensing

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.camera.view.PreviewView
import com.focustelehealth.app.BuildConfig
import com.presagetech.smartspectra.CameraSelection
import com.presagetech.smartspectra.SmartSpectraConfig
import com.presagetech.smartspectra.SmartSpectraSdk
import com.presagetech.smartspectra.ValidationCode
import com.presagetech.smartspectra.proto.MetricTypesProto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Owns Presage SmartSpectra initialization, camera integration,
 * 30-second measurement threshold collection, authentic SDK waveform buffering,
 * validation status tracking, and conversion into application data models.
 */
class VitalsSensorManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val _sensorState = MutableStateFlow(SensorState())
    val sensorState: StateFlow<SensorState> = _sensorState.asStateFlow()

    @Volatile
    private var sdk: SmartSpectraSdk? = null
    private var initJob: Job? = null
    private var metricsJob: Job? = null
    private var startJob: Job? = null
    private var countdownJob: Job? = null
    @Volatile
    private var manualSpo2: Int? = null

    private val bufferLock = Any()

    // Accumulated measurement buffers (preferring SDK `stable == true` & in-range readings)
    private val stablePulseList = mutableListOf<Int>()
    private val allPulseList = mutableListOf<Int>()
    private val stableHrvList = mutableListOf<Int>()
    private val allHrvList = mutableListOf<Int>()
    private val stableBrList = mutableListOf<Int>()
    private val allBrList = mutableListOf<Int>()

    // Authentic waveform trace rolling buffers
    private val pulseWaveformBuffer = mutableListOf<SignalSample>()
    private val breathingWaveformBuffer = mutableListOf<SignalSample>()
    private var lastPulseTraceTimestamp: Long = Long.MIN_VALUE
    private var lastBreathingTraceTimestamp: Long = Long.MIN_VALUE
    private var lastUiUpdateElapsedMs: Long = 0L

    // Track current SDK ValidationStatus without letting timer ticks overwrite warnings
    @Volatile
    private var currentValidationOk: Boolean = false
    @Volatile
    private var currentValidationCodeName: String = "STANDBY"
    @Volatile
    private var currentValidationHint: String = ""

    // Demo-only continuous phase trackers
    private var demoPulsePhase = 0f
    private var demoBreathingPhase = 0f

    // Callback invoked when a measurement session completes with captured vitals
    var onMeasurementCompleted: ((VitalsReading) -> Unit)? = null

    companion object {
        private const val TAG = "VitalsSensorManager"
        const val SCAN_DURATION_SECONDS = 30
        private const val MAX_PULSE_WAVEFORM_POINTS = 150
        private const val MAX_BREATHING_WAVEFORM_POINTS = 180
        private const val UI_EMIT_MIN_INTERVAL_MS = 66L // ~15 Hz smooth UI updates without main-thread saturation

        private val FULL_REQUESTED_METRICS = listOf(
            MetricTypesProto.MetricType.PULSE_RATE,
            MetricTypesProto.MetricType.ARTERIAL_PRESSURE_TRACE,
            MetricTypesProto.MetricType.HRV,
            MetricTypesProto.MetricType.BREATHING_RATE,
            MetricTypesProto.MetricType.CHEST_BREATHING,
            MetricTypesProto.MetricType.RESPIRATORY_LINE_LENGTH
        )

        private val CORE_ON_DEVICE_METRICS = listOf(
            MetricTypesProto.MetricType.PULSE_RATE,
            MetricTypesProto.MetricType.HRV,
            MetricTypesProto.MetricType.BREATHING_RATE,
            MetricTypesProto.MetricType.CHEST_BREATHING,
            MetricTypesProto.MetricType.RESPIRATORY_LINE_LENGTH
        )
    }

    init {
        initializeSdkAsync()
    }

    private fun initializeSdkAsync() {
        val apiKey = BuildConfig.PRESAGE_API_KEY

        if (apiKey.isBlank() || apiKey == "YOUR_PRESAGE_API_KEY_HERE") {
            _sensorState.update {
                it.copy(
                    isInitialized = false,
                    sensorError = SensorError.ApiKeyMissing,
                    processingStatus = "Presage API key not configured. Demo Mode available."
                )
            }
            return
        }

        initJob = scope.launch(Dispatchers.IO) {
            try {
                // Pre-load the large C++ native library off the Main UI thread to keep cold start 60fps
                try {
                    System.loadLibrary("smartspectra_jni")
                } catch (_: Throwable) {
                    // Fallback to SDK's internal loader
                }

                // Pre-warm DNS and TLS connection in parallel with SDK setup
                launch { prewarmPresageEndpoint() }

                val config = SmartSpectraConfig().apply {
                    this.apiKey = apiKey
                    imageOutputEnabled = false
                    requestedMetrics = FULL_REQUESTED_METRICS
                }

                // ProcessLifecycleOwner observer registration inside SmartSpectraSdk.initialize requires Main thread
                val initializedSdk = withContext(Dispatchers.Main) {
                    SmartSpectraSdk.initialize(
                        context.applicationContext,
                        config
                    ).also { sdkInstance ->
                        attachSdkObservers(sdkInstance)
                    }
                }
                sdk = initializedSdk

                _sensorState.update {
                    it.copy(
                        isInitialized = true,
                        sensorError = null,
                        signalQuality = "Ready",
                        processingStatus = "Sensor initialized and ready"
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "SmartSpectra initialization failed", e)
                sdk = null

                _sensorState.update {
                    it.copy(
                        isInitialized = false,
                        sensorError = SensorError.InitializationFailed(
                            e.message ?: "SDK initialization failed"
                        ),
                        processingStatus = "Initialization failed: ${e.message}"
                    )
                }
            }
        }
    }

    private fun attachSdkObservers(initializedSdk: SmartSpectraSdk) {
        initializedSdk.validationStatus.observeForever { validation ->
            if (validation != null && _sensorState.value.isScanning && !_sensorState.value.isDemoMode) {
                val isOk = validation.code == ValidationCode.OK
                val codeName = validation.code.name
                val hint = mapValidationHint(validation.code, validation.hint)

                currentValidationOk = isOk
                currentValidationCodeName = codeName
                currentValidationHint = hint

                _sensorState.update { state ->
                    if (state.validationCodeName == codeName && state.validationHint == hint) {
                        state
                    } else {
                        state.copy(
                            isValidationOk = isOk,
                            validationCodeName = codeName,
                            validationHint = hint,
                            signalQuality = when (validation.code) {
                                ValidationCode.OK -> "Good"
                                ValidationCode.CAMERA_TUNING -> "Tuning"
                                else -> "Adjusting"
                            },
                            processingStatus = hint
                        )
                    }
                }
            }
        }

        initializedSdk.error.observeForever { err ->
            if (err != null) {
                Log.w(TAG, "SmartSpectra SDK error reported: code=${err.code}, msg=${err.message}")
                _sensorState.update { state ->
                    state.copy(
                        sensorError = SensorError.ProcessingError("${err.code}: ${err.message}"),
                        processingStatus = "Sensor alert: ${err.message}"
                    )
                }
            }
        }
    }

    private fun mapValidationHint(code: ValidationCode, rawHint: String): String {
        return when (code) {
            ValidationCode.OK -> "Positioning optimal • Measuring steady signal..."
            ValidationCode.NO_FACE_FOUND -> "No face detected • Look directly at camera"
            ValidationCode.MULTIPLE_FACES_FOUND -> "Multiple faces detected • Keep one person in view"
            ValidationCode.FACE_NOT_CENTERED -> "Center your face in the preview"
            ValidationCode.FACE_NOT_FORWARD -> "Face camera squarely — avoid turning head"
            ValidationCode.FACE_SIZE_OUT_OF_RANGE -> "Adjust camera distance to fit framing guide"
            ValidationCode.FACE_TOO_FAR -> "Move slightly closer to camera"
            ValidationCode.FACE_TOO_CLOSE -> "Move slightly back from camera"
            ValidationCode.FACE_TOO_HIGH -> "Tilt camera slightly up or lower head"
            ValidationCode.FACE_TOO_LOW -> "Tilt camera slightly down or raise head"
            ValidationCode.TOO_DARK -> "Lighting too dim • Move to brighter steady light"
            ValidationCode.TOO_BRIGHT -> "Too bright or harsh backlight • Reduce glare"
            ValidationCode.CHEST_NOT_VISIBLE -> "Keep upper chest visible for breathing trace"
            ValidationCode.CAMERA_TUNING -> "Camera auto-exposure adjusting • Hold still"
            ValidationCode.FRAME_RATE_TOO_LOW -> "Frame rate too low • Improve lighting & hold steady"
            ValidationCode.EXCESSIVE_MOTION -> "Excessive motion detected • Hold still"
        }.ifBlank { rawHint.ifBlank { "Aligning sensor..." } }
    }

    fun onCameraPermissionResult(granted: Boolean) {
        _sensorState.update {
            it.copy(
                cameraPermissionGranted = granted,
                sensorError = if (granted) null else SensorError.CameraPermissionDenied
            )
        }
    }

    fun startScanning(previewView: PreviewView? = null) {
        resetBuffers()

        _sensorState.update {
            it.copy(
                isScanning = true,
                isScanComplete = false,
                scanTimeRemainingSeconds = SCAN_DURATION_SECONDS,
                elapsedScanSeconds = 0,
                scanProgress = 0f,
                sensorError = null,
                latestReading = null,
                isValidationOk = it.isDemoMode,
                validationCodeName = if (it.isDemoMode) "OK" else "CAMERA_TUNING",
                validationHint = if (it.isDemoMode) "Demo signal active" else "Starting camera & aligning sensor...",
                signalQuality = if (it.isDemoMode) "Good" else "Tuning",
                processingStatus = "Starting 30-second physiological scan..."
            )
        }

        if (_sensorState.value.isDemoMode) {
            startDemoScan()
            return
        }

        if (!_sensorState.value.cameraPermissionGranted) {
            _sensorState.update {
                it.copy(
                    isScanning = false,
                    sensorError = SensorError.CameraPermissionDenied,
                    processingStatus = "Camera permission required"
                )
            }
            return
        }

        if (previewView == null) {
            _sensorState.update {
                it.copy(
                    isScanning = false,
                    sensorError = SensorError.ProcessingError("Camera preview is not available"),
                    processingStatus = "Camera preview not ready"
                )
            }
            return
        }

        startJob?.cancel()
        startJob = scope.launch {
            try {
                // Ensure background SDK initialization finished cleanly before inspecting `sdk`
                initJob?.join()

                val activeSdk = sdk
                if (activeSdk == null || !_sensorState.value.isInitialized) {
                    _sensorState.update {
                        it.copy(
                            isScanning = false,
                            sensorError = SensorError.ApiKeyMissing,
                            processingStatus = "Sensor is not initialized"
                        )
                    }
                    return@launch
                }

                activeSdk.config.previewSurfaceProvider = previewView.surfaceProvider
                activeSdk.config.requestedMetrics = FULL_REQUESTED_METRICS

                try {
                    activeSdk.useCamera(CameraSelection.Front)
                } catch (e: Exception) {
                    Log.w(TAG, "useCamera(Front) notice: ${e.message}")
                }

                // Collect & buffer physiological metrics off the Main thread
                metricsJob?.cancelAndJoin()
                metricsJob = launch(Dispatchers.Default) {
                    activeSdk.metricsFlow.collect { metrics ->
                        updateFromMetrics(metrics)
                    }
                }

                prewarmPresageEndpoint()
                startSdkWithResilience(activeSdk)

                startCountdownTimer()
            } catch (e: Exception) {
                Log.e(TAG, "startScanning failed", e)
                metricsJob?.cancel()
                metricsJob = null

                val isNetworkError = e.message?.contains("network", ignoreCase = true) == true ||
                    e.message?.contains("timeout", ignoreCase = true) == true ||
                    e.message?.contains("timed out", ignoreCase = true) == true

                val userMessage = if (isNetworkError) {
                    "Network error during sensor licensing. Check internet connection or use Demo Mode."
                } else {
                    "Scan error: ${e.message ?: "Please retry"}"
                }

                _sensorState.update {
                    it.copy(
                        isScanning = false,
                        sensorError = SensorError.ProcessingError(userMessage),
                        processingStatus = userMessage
                    )
                }
            }
        }
    }

    private suspend fun startSdkWithResilience(activeSdk: SmartSpectraSdk) {
        var started = false
        var lastException: Exception? = null
        val maxAttempts = 3

        for (attempt in 1..maxAttempts) {
            try {
                if (attempt > 1) {
                    _sensorState.update {
                        it.copy(processingStatus = "Connecting sensor (attempt $attempt/$maxAttempts)...")
                    }
                }
                activeSdk.start()
                started = true
                Log.i(TAG, "SmartSpectraSdk started successfully on attempt $attempt")
                break
            } catch (e: Exception) {
                val msg = e.message ?: ""
                Log.w(TAG, "SmartSpectraSdk start attempt $attempt failed: $msg")
                lastException = e

                val isArterialModelError = msg.contains("phasic-bp", ignoreCase = true) ||
                    msg.contains("model load", ignoreCase = true) ||
                    msg.contains("fetch model", ignoreCase = true)

                if (isArterialModelError) {
                    if (msg.contains("already in progress", ignoreCase = true) && attempt < maxAttempts) {
                        delay(2500L)
                        continue
                    }
                    Log.w(TAG, "Falling back to core on-device metrics without ARTERIAL_PRESSURE_TRACE")
                    activeSdk.config.requestedMetrics = CORE_ON_DEVICE_METRICS
                    try {
                        activeSdk.start()
                        started = true
                        Log.i(TAG, "SmartSpectraSdk started with core on-device metrics")
                        break
                    } catch (fallbackEx: Exception) {
                        lastException = fallbackEx
                    }
                }

                if (attempt < maxAttempts) {
                    delay(1200L * attempt)
                }
            }
        }

        if (!started) {
            throw lastException ?: Exception("SmartSpectra sensor connection failed")
        }
    }

    private fun resetBuffers() {
        synchronized(bufferLock) {
            stablePulseList.clear()
            allPulseList.clear()
            stableHrvList.clear()
            allHrvList.clear()
            stableBrList.clear()
            allBrList.clear()
            pulseWaveformBuffer.clear()
            breathingWaveformBuffer.clear()
            lastPulseTraceTimestamp = Long.MIN_VALUE
            lastBreathingTraceTimestamp = Long.MIN_VALUE
            lastUiUpdateElapsedMs = 0L
            demoPulsePhase = 0f
            demoBreathingPhase = 0f
        }
        currentValidationOk = false
        currentValidationCodeName = "CAMERA_TUNING"
        currentValidationHint = ""
    }

    private suspend fun prewarmPresageEndpoint() = withContext(Dispatchers.IO) {
        try {
            val url = java.net.URL("https://cont-api.physiology.presagetech.com/")
            val conn = url.openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            conn.requestMethod = "GET"
            conn.responseCode
            conn.disconnect()
            Log.d(TAG, "Presage endpoint pre-warmed successfully")
        } catch (e: Exception) {
            Log.d(TAG, "Presage endpoint pre-warm note: ${e.message}")
        }
    }

    private fun startCountdownTimer() {
        countdownJob?.cancel()
        countdownJob = scope.launch(Dispatchers.Default) {
            for (sec in SCAN_DURATION_SECONDS downTo 1) {
                val elapsed = SCAN_DURATION_SECONDS - sec
                _sensorState.update { state ->
                    val statusText = if (state.validationHint.isNotBlank()) {
                        "${state.validationHint} (${sec}s)"
                    } else {
                        "Measuring physiological signals (${sec}s remaining)..."
                    }

                    state.copy(
                        scanTimeRemainingSeconds = sec,
                        elapsedScanSeconds = elapsed,
                        scanProgress = elapsed.toFloat() / SCAN_DURATION_SECONDS.toFloat(),
                        processingStatus = statusText
                    )
                }
                delay(1000L)
            }

            completeMeasurementSession()
        }
    }

    private fun startDemoScan() {
        countdownJob?.cancel()
        countdownJob = scope.launch(Dispatchers.Default) {
            // 12.5 Hz (80ms step) off the Main thread for smooth curves without saturating Compose
            val stepMs = 80L
            val ticksPerSecond = 12
            val totalTicks = SCAN_DURATION_SECONDS * ticksPerSecond

            for (tick in 0 until totalTicks) {
                val elapsedSec = tick / ticksPerSecond
                val remSec = (SCAN_DURATION_SECONDS - elapsedSec).coerceAtLeast(1)

                val simPulse = 72 + (sin(elapsedSec * 0.35) * 3).roundToInt()
                val simHrv = 66 + (sin(elapsedSec * 0.25) * 5).roundToInt()
                val simBr = 15 + (sin(elapsedSec * 0.18) * 1.5).roundToInt()

                var pulseSnapshot: List<SignalSample>
                var breathingSnapshot: List<SignalSample>
                synchronized(bufferLock) {
                    if (tick % ticksPerSecond == 0) {
                        stablePulseList.add(simPulse)
                        allPulseList.add(simPulse)
                        stableHrvList.add(simHrv)
                        allHrvList.add(simHrv)
                        stableBrList.add(simBr)
                        allBrList.add(simBr)
                    }
                    appendDemoWaveformSamples(simPulse.toFloat(), simBr.toFloat(), dtSec = stepMs / 1000f)
                    pulseSnapshot = ArrayList(pulseWaveformBuffer)
                    breathingSnapshot = ArrayList(breathingWaveformBuffer)
                }

                val confidenceRamp = (18 + ((tick.toFloat() / totalTicks) * 80f)).roundToInt().coerceIn(18, 98)
                val isSettled = tick >= 24

                val reading = VitalsReading(
                    pulseBpm = if (tick >= ticksPerSecond) simPulse else null,
                    hrvRmssdMs = if (tick >= ticksPerSecond * 2) simHrv else null,
                    breathingRateBpm = if (tick >= ticksPerSecond + 6) simBr else null,
                    manualSpo2Pct = manualSpo2 ?: 98,
                    confidencePct = confidenceRamp,
                    timestamp = System.currentTimeMillis(),
                    isDemoData = true,
                    pulseConfidencePct = confidenceRamp,
                    hrvConfidencePct = if (tick >= ticksPerSecond * 2) (confidenceRamp - 6).coerceAtLeast(10) else 0,
                    breathingConfidencePct = (confidenceRamp + 2).coerceAtMost(99),
                    pulseStable = isSettled,
                    hrvStable = isSettled,
                    breathingStable = isSettled,
                    breathingWaveform = breathingSnapshot,
                    arterialPressureWaveform = pulseSnapshot
                )

                _sensorState.update {
                    it.copy(
                        isScanning = true,
                        isValidationOk = true,
                        validationCodeName = "OK",
                        validationHint = "Demo optical signal active",
                        signalQuality = "Good",
                        scanTimeRemainingSeconds = remSec,
                        elapsedScanSeconds = elapsedSec,
                        scanProgress = tick.toFloat() / totalTicks.toFloat(),
                        latestReading = reading,
                        processingStatus = "Demo scan in progress (${remSec}s remaining)..."
                    )
                }
                delay(stepMs)
            }

            completeMeasurementSession()
        }
    }

    private fun appendDemoWaveformSamples(pulseBpm: Float, breathingBpm: Float, dtSec: Float) {
        val now = System.currentTimeMillis()
        val pulseFreq = pulseBpm.coerceIn(40f, 180f) / 60f
        demoPulsePhase = (demoPulsePhase + 2f * Math.PI.toFloat() * pulseFreq * dtSec) % (2f * Math.PI.toFloat())
        val pulseVal = (sin(demoPulsePhase) +
            0.35f * sin(2f * demoPulsePhase - 0.5f) +
            0.12f * sin(3f * demoPulsePhase - 1.0f))

        pulseWaveformBuffer.add(SignalSample(value = pulseVal, stable = true, timestamp = now))
        if (pulseWaveformBuffer.size > MAX_PULSE_WAVEFORM_POINTS) {
            pulseWaveformBuffer.removeAt(0)
        }

        val brFreq = breathingBpm.coerceIn(4f, 40f) / 60f
        demoBreathingPhase = (demoBreathingPhase + 2f * Math.PI.toFloat() * brFreq * dtSec) % (2f * Math.PI.toFloat())
        val brVal = sin(demoBreathingPhase)

        breathingWaveformBuffer.add(SignalSample(value = brVal, stable = true, timestamp = now))
        if (breathingWaveformBuffer.size > MAX_BREATHING_WAVEFORM_POINTS) {
            breathingWaveformBuffer.removeAt(0)
        }
    }

    private suspend fun completeMeasurementSession(isEarlyStop: Boolean = false) {
        countdownJob?.cancel()
        countdownJob = null

        stopScanningSdk()

        var finalPulse: Int?
        var finalHrv: Int?
        var finalBr: Int?
        var pulseSnapshot: List<SignalSample>
        var breathingSnapshot: List<SignalSample>

        synchronized(bufferLock) {
            finalPulse = selectConsolidatedMetric(stablePulseList, allPulseList, _sensorState.value.latestReading?.pulseBpm)
            finalHrv = selectConsolidatedMetric(stableHrvList, allHrvList, _sensorState.value.latestReading?.hrvRmssdMs)
            finalBr = selectConsolidatedMetric(stableBrList, allBrList, _sensorState.value.latestReading?.breathingRateBpm)
            pulseSnapshot = ArrayList(pulseWaveformBuffer)
            breathingSnapshot = ArrayList(breathingWaveformBuffer)
        }

        val hasAnyMetric = finalPulse != null || finalHrv != null || finalBr != null
        val finalConfidence = _sensorState.value.latestReading?.confidencePct ?: 0

        val completedReading = if (hasAnyMetric) {
            (_sensorState.value.latestReading?.copy(
                pulseBpm = finalPulse,
                hrvRmssdMs = finalHrv,
                breathingRateBpm = finalBr,
                manualSpo2Pct = manualSpo2 ?: _sensorState.value.latestReading?.manualSpo2Pct,
                confidencePct = finalConfidence,
                timestamp = System.currentTimeMillis(),
                isDemoData = _sensorState.value.isDemoMode,
                breathingWaveform = breathingSnapshot,
                arterialPressureWaveform = pulseSnapshot
            ) ?: VitalsReading(
                pulseBpm = finalPulse,
                hrvRmssdMs = finalHrv,
                breathingRateBpm = finalBr,
                manualSpo2Pct = manualSpo2,
                confidencePct = finalConfidence,
                timestamp = System.currentTimeMillis(),
                isDemoData = _sensorState.value.isDemoMode,
                breathingWaveform = breathingSnapshot,
                arterialPressureWaveform = pulseSnapshot
            ))
        } else {
            _sensorState.value.latestReading
        }

        val statusMsg = when {
            !hasAnyMetric -> "Scan finished — no stable vitals captured. Check lighting, stillness, and framing."
            isEarlyStop -> "Measurement stopped. Consolidated results ready!"
            else -> "30-Second measurement complete! Results ready."
        }

        _sensorState.update {
            it.copy(
                isScanning = false,
                isScanComplete = hasAnyMetric,
                scanTimeRemainingSeconds = 0,
                scanProgress = if (hasAnyMetric) 1.0f else 0f,
                latestReading = completedReading,
                processingStatus = statusMsg
            )
        }

        if (completedReading != null && hasAnyMetric) {
            onMeasurementCompleted?.invoke(completedReading)
            Log.i(TAG, "Measurement complete (earlyStop=$isEarlyStop): pulse=$finalPulse, hrv=$finalHrv, br=$finalBr, conf=$finalConfidence%")
        }
    }

    private fun selectConsolidatedMetric(
        stableValues: List<Int>,
        allValues: List<Int>,
        fallbackLatest: Int?
    ): Int? {
        return when {
            stableValues.isNotEmpty() -> stableValues.average().roundToInt()
            allValues.isNotEmpty() -> allValues.average().roundToInt()
            else -> fallbackLatest
        }
    }

    private fun updateFromMetrics(
        metrics: com.presagetech.smartspectra.proto.MetricsProto.Metrics
    ) {
        val breathingRate = if (metrics.hasBreathing()) metrics.breathing.rateList.lastOrNull() else null
        val pulseRate = if (metrics.hasCardio()) metrics.cardio.pulseRateList.lastOrNull() else null
        val hrv = if (metrics.hasCardio()) metrics.cardio.hrvList.lastOrNull() else null

        var pulseSnapshot: List<SignalSample>
        var breathingSnapshot: List<SignalSample>
        val shouldEmitUi: Boolean

        synchronized(bufferLock) {
            pulseRate?.let { m ->
                val bpm = m.value.roundToInt()
                if (bpm in 40..180) {
                    allPulseList.add(bpm)
                    if (m.stable && currentValidationOk) stablePulseList.add(bpm)
                }
            }
            hrv?.let { h ->
                val rmssd = h.rmssd.roundToInt()
                if (rmssd in 5..300) {
                    allHrvList.add(rmssd)
                    if (h.stable && currentValidationOk) stableHrvList.add(rmssd)
                }
            }
            breathingRate?.let { b ->
                val br = b.value.roundToInt()
                if (br in 4..40) {
                    allBrList.add(br)
                    if (b.stable && currentValidationOk) stableBrList.add(br)
                }
            }

            if (metrics.hasCardio() && metrics.cardio.arterialPressureTraceCount > 0) {
                for (sample in metrics.cardio.arterialPressureTraceList) {
                    if (sample.timestamp > lastPulseTraceTimestamp) {
                        lastPulseTraceTimestamp = sample.timestamp
                        pulseWaveformBuffer.add(
                            SignalSample(
                                value = sample.value,
                                stable = sample.stable && currentValidationOk,
                                timestamp = sample.timestamp
                            )
                        )
                        if (pulseWaveformBuffer.size > MAX_PULSE_WAVEFORM_POINTS) {
                            pulseWaveformBuffer.removeAt(0)
                        }
                    }
                }
            }

            if (metrics.hasBreathing() && metrics.breathing.upperTraceCount > 0) {
                for (sample in metrics.breathing.upperTraceList) {
                    if (sample.timestamp > lastBreathingTraceTimestamp) {
                        lastBreathingTraceTimestamp = sample.timestamp
                        breathingWaveformBuffer.add(
                            SignalSample(
                                value = sample.value,
                                stable = sample.stable && currentValidationOk,
                                timestamp = sample.timestamp
                            )
                        )
                        if (breathingWaveformBuffer.size > MAX_BREATHING_WAVEFORM_POINTS) {
                            breathingWaveformBuffer.removeAt(0)
                        }
                    }
                }
            }

            val nowElapsed = SystemClock.elapsedRealtime()
            shouldEmitUi = (nowElapsed - lastUiUpdateElapsedMs) >= UI_EMIT_MIN_INTERVAL_MS
            if (!shouldEmitUi) {
                return
            }
            lastUiUpdateElapsedMs = nowElapsed
            pulseSnapshot = ArrayList(pulseWaveformBuffer)
            breathingSnapshot = ArrayList(breathingWaveformBuffer)
        }

        val pulseConfidence = pulseRate?.let { confidenceToPercent(it.confidence) }
        val hrvConfidence = hrv?.let { confidenceToPercent(it.confidence) }
        val breathingConfidence = breathingRate?.let { confidenceToPercent(it.confidence) }

        val nonZeroConfidences = listOfNotNull(
            pulseConfidence,
            breathingConfidence,
            hrvConfidence?.takeIf { it > 0 }
        )

        val overallConfidence = if (nonZeroConfidences.isNotEmpty()) {
            nonZeroConfidences.average().roundToInt()
        } else {
            listOfNotNull(pulseConfidence, hrvConfidence, breathingConfidence)
                .takeIf { it.isNotEmpty() }
                ?.average()
                ?.roundToInt()
                ?: 0
        }

        val reading = VitalsReading(
            pulseBpm = pulseRate?.value?.roundToInt() ?: _sensorState.value.latestReading?.pulseBpm,
            hrvRmssdMs = hrv?.rmssd?.roundToInt() ?: _sensorState.value.latestReading?.hrvRmssdMs,
            breathingRateBpm = breathingRate?.value?.roundToInt() ?: _sensorState.value.latestReading?.breathingRateBpm,
            manualSpo2Pct = manualSpo2,
            confidencePct = overallConfidence,
            timestamp = System.currentTimeMillis(),
            isDemoData = false,
            pulseConfidencePct = pulseConfidence,
            hrvConfidencePct = hrvConfidence,
            breathingConfidencePct = breathingConfidence,
            pulseStable = pulseRate?.stable,
            hrvStable = hrv?.stable,
            breathingStable = breathingRate?.stable,
            breathingWaveform = breathingSnapshot,
            arterialPressureWaveform = pulseSnapshot
        )

        _sensorState.update { state ->
            val statusMsg = if (!state.isValidationOk && state.validationHint.isNotBlank()) {
                "${state.validationHint} (${state.scanTimeRemainingSeconds}s)"
            } else {
                "Measuring physiological signals (${state.scanTimeRemainingSeconds}s remaining)..."
            }
            state.copy(
                latestReading = reading,
                processingStatus = statusMsg
            )
        }
    }

    private fun confidenceToPercent(confidence: Float): Int {
        return (confidence * 100f).roundToInt().coerceIn(0, 100)
    }

    private fun stopScanningSdk() {
        startJob?.cancel()
        startJob = null

        metricsJob?.cancel()
        metricsJob = null

        if (!_sensorState.value.isDemoMode && sdk != null) {
            scope.launch(Dispatchers.Default) {
                try {
                    sdk?.stop()
                } catch (e: Exception) {
                    Log.w(TAG, "SDK stop notice: ${e.message}")
                }
            }
        }
    }

    fun stopScanning() {
        countdownJob?.cancel()
        countdownJob = null

        scope.launch {
            val hasData = synchronized(bufferLock) {
                allPulseList.isNotEmpty() ||
                    allHrvList.isNotEmpty() ||
                    allBrList.isNotEmpty()
            } || _sensorState.value.latestReading?.let {
                it.pulseBpm != null || it.hrvRmssdMs != null || it.breathingRateBpm != null
            } == true

            if (hasData) {
                completeMeasurementSession(isEarlyStop = true)
            } else {
                stopScanningSdk()
                _sensorState.update {
                    it.copy(
                        isScanning = false,
                        isScanComplete = false,
                        processingStatus = "Scan stopped before vitals were detected"
                    )
                }
            }
        }
    }

    fun loadDemoVitals() {
        stopScanning()

        val demoReading = DemoVitalsProvider.createDemoReading()
        synchronized(bufferLock) {
            pulseWaveformBuffer.clear()
            pulseWaveformBuffer.addAll(demoReading.arterialPressureWaveform)
            breathingWaveformBuffer.clear()
            breathingWaveformBuffer.addAll(demoReading.breathingWaveform)
        }

        _sensorState.update {
            it.copy(
                isDemoMode = true,
                isScanning = false,
                isScanComplete = true,
                isValidationOk = true,
                validationCodeName = "OK",
                validationHint = "Synthetic demo waveforms active",
                signalQuality = "Good",
                scanTimeRemainingSeconds = 0,
                elapsedScanSeconds = SCAN_DURATION_SECONDS,
                scanProgress = 1.0f,
                latestReading = demoReading,
                processingStatus = "Displaying synthetic demo vitals",
                sensorError = null
            )
        }
    }

    fun clearDemoData() {
        resetBuffers()
        _sensorState.update {
            it.copy(
                isDemoMode = false,
                isScanning = false,
                isScanComplete = false,
                isValidationOk = false,
                validationCodeName = "STANDBY",
                validationHint = "",
                signalQuality = "Standby",
                scanTimeRemainingSeconds = SCAN_DURATION_SECONDS,
                elapsedScanSeconds = 0,
                scanProgress = 0f,
                latestReading = null,
                processingStatus = "Demo data cleared"
            )
        }
    }

    fun setManualSpo2(value: Int?) {
        manualSpo2 = value
        _sensorState.update { state ->
            val current = state.latestReading
            if (current != null) {
                state.copy(latestReading = current.copy(manualSpo2Pct = value))
            } else {
                state
            }
        }
    }
}
