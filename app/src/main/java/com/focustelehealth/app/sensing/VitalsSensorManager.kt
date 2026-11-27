package com.focustelehealth.app.sensing

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.camera.view.PreviewView
import com.focustelehealth.app.BuildConfig
import com.presagetech.smartspectra.CameraSelection
import com.presagetech.smartspectra.FrameTransform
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
    private var cameraCaptureManager: AdaptiveCameraCaptureManager? = null
    private var initJob: Job? = null
    private var metricsJob: Job? = null
    private var startJob: Job? = null
    private var stopJob: Job? = null
    private var countdownJob: Job? = null

    private val bufferLock = Any()

    // Accumulated measurement buffers (preferring SDK `stable == true` & in-range readings)
    private val stablePulseList = mutableListOf<Int>()
    private val allPulseList = mutableListOf<Int>()
    private val stableHrvList = mutableListOf<Int>()
    private val allHrvList = mutableListOf<Int>()
    private val stableIbiHrvList = mutableListOf<Int>()
    private val ibiHrvList = mutableListOf<Int>()
    private val stableBrList = mutableListOf<Int>()
    private val allBrList = mutableListOf<Int>()

    // Authentic waveform trace rolling buffers (short render buffer + full 60s beat-to-beat HRV buffer)
    private val pulseWaveformBuffer = mutableListOf<SignalSample>()
    private val hrvTraceBuffer = mutableListOf<SignalSample>()
    private val breathingWaveformBuffer = mutableListOf<SignalSample>()
    private var lastPulseTraceTimestamp: Long = Long.MIN_VALUE
    private var lastBreathingTraceTimestamp: Long = Long.MIN_VALUE
    private var lastUiUpdateElapsedMs: Long = 0L
    private var lastHrvEvalElapsedMs: Long = 0L
    private var lastStatsLogElapsedMs: Long = 0L

    // Latest cached per-metric fields so intermediate emissions don't wipe prior confidences
    private var hasNativeSdkHrv: Boolean = false
    private var latestPulseBpm: Int? = null
    private var latestPulseConf: Int? = null
    private var latestPulseStable: Boolean? = null
    private var latestNativeHrvRmssd: Int? = null
    private var latestNativeHrvConf: Int? = null
    private var latestNativeHrvStable: Boolean? = null
    private var latestIbiEstimate: HrvEstimate? = null
    private var latestBrBpm: Int? = null
    private var latestBrConf: Int? = null
    private var latestBrStable: Boolean? = null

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
        const val FULL_HRV_SCAN_DURATION_SECONDS = 60
        private const val MAX_PULSE_WAVEFORM_POINTS = 150
        private const val MAX_HRV_TRACE_POINTS = 1800
        private const val MAX_BREATHING_WAVEFORM_POINTS = 180
        private const val UI_EMIT_MIN_INTERVAL_MS = 66L // ~15 Hz smooth UI updates without main-thread saturation
        private const val HRV_EVAL_INTERVAL_MS = 500L // ~2 Hz live optical RMSSD estimation on Dispatchers.Default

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

        private val FACE_TRACKING_ISSUE_CODES = setOf(
            ValidationCode.NO_FACE_FOUND,
            ValidationCode.FACE_NOT_CENTERED,
            ValidationCode.FACE_NOT_FORWARD,
            ValidationCode.FACE_SIZE_OUT_OF_RANGE,
            ValidationCode.FACE_TOO_FAR,
            ValidationCode.FACE_TOO_CLOSE,
            ValidationCode.FACE_TOO_HIGH,
            ValidationCode.FACE_TOO_LOW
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
                    runCatching {
                        val currentLogLevel = this::class.java.getMethod("getLogLevel").invoke(this)
                        val debugLevel = currentLogLevel?.javaClass?.enumConstants?.firstOrNull()
                        if (debugLevel != null) {
                            this::class.java.getMethod("setLogLevel", currentLogLevel.javaClass).invoke(this, debugLevel)
                            Log.d(TAG, "Enabled SmartSpectra diagnostic logLevel=$debugLevel")
                        }
                    }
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
        initializedSdk.processingStatus.observeForever { procStatus ->
            Log.d(TAG, "SmartSpectra processingStatus=$procStatus (isScanning=${_sensorState.value.isScanning})")
        }

        initializedSdk.validationStatus.observeForever { validation ->
            if (validation != null && _sensorState.value.isScanning && !_sensorState.value.isDemoMode) {
                val isOk = validation.code == ValidationCode.OK
                val codeName = validation.code.name
                val hint = mapValidationHint(validation.code, validation.hint)
                if (codeName != currentValidationCodeName) {
                    Log.d(TAG, "SmartSpectra validationStatus=$codeName rawHint='${validation.hint}' isOk=$isOk")
                }

                currentValidationOk = isOk
                currentValidationCodeName = codeName
                currentValidationHint = hint

                _sensorState.update { state ->
                    val sawLowFps = state.sawLowFrameRateDuringScan ||
                        validation.code == ValidationCode.FRAME_RATE_TOO_LOW
                    val sawFaceIssue = state.sawFaceTrackingIssueDuringScan ||
                        validation.code in FACE_TRACKING_ISSUE_CODES
                    if (state.validationCodeName == codeName &&
                        state.validationHint == hint &&
                        state.sawLowFrameRateDuringScan == sawLowFps &&
                        state.sawFaceTrackingIssueDuringScan == sawFaceIssue
                    ) {
                        state
                    } else {
                        state.copy(
                            isValidationOk = isOk,
                            validationCodeName = codeName,
                            validationHint = hint,
                            sawLowFrameRateDuringScan = sawLowFps,
                            sawFaceTrackingIssueDuringScan = sawFaceIssue,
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

    fun setScanDurationSeconds(seconds: Int) {
        val normalized = if (seconds >= FULL_HRV_SCAN_DURATION_SECONDS) {
            FULL_HRV_SCAN_DURATION_SECONDS
        } else {
            SCAN_DURATION_SECONDS
        }
        _sensorState.update { state ->
            if (state.isScanning) {
                state
            } else {
                state.copy(
                    scanDurationSeconds = normalized,
                    scanTimeRemainingSeconds = if (state.isScanComplete) 0 else normalized
                )
            }
        }
    }

    fun startScanning(
        previewView: PreviewView? = null,
        durationSeconds: Int = _sensorState.value.scanDurationSeconds
    ) {
        val targetDuration = if (durationSeconds >= FULL_HRV_SCAN_DURATION_SECONDS) {
            FULL_HRV_SCAN_DURATION_SECONDS
        } else {
            SCAN_DURATION_SECONDS
        }
        resetBuffers()

        _sensorState.update {
            it.copy(
                isScanning = true,
                isScanComplete = false,
                scanDurationSeconds = targetDuration,
                scanTimeRemainingSeconds = targetDuration,
                elapsedScanSeconds = 0,
                scanProgress = 0f,
                sensorError = null,
                latestReading = null,
                isValidationOk = it.isDemoMode,
                validationCodeName = if (it.isDemoMode) "OK" else "CAMERA_TUNING",
                validationHint = if (it.isDemoMode) "Demo signal active" else "Starting camera & optimizing light...",
                signalQuality = if (it.isDemoMode) "Good" else "Tuning",
                sawLowFrameRateDuringScan = false,
                sawFaceTrackingIssueDuringScan = false,
                measuredFps = null,
                sceneLuminance = null,
                exposureCompensationEv = 0,
                hasAttemptedScan = false,
                processingStatus = "Starting ${targetDuration}-second physiological scan..."
            )
        }

        if (_sensorState.value.isDemoMode) {
            startDemoScan(targetDuration)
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
                // Ensure any previous SDK stop and background initialization finished cleanly
                stopJob?.join()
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

                activeSdk.config.requestedMetrics = FULL_REQUESTED_METRICS

                val lifecycleOwner = previewView.context.findLifecycleOwner()
                    ?: context.findLifecycleOwner()

                val captureManager = if (lifecycleOwner != null) {
                    activeSdk.config.previewSurfaceProvider = null
                    val customInput = activeSdk.useCustomInput(FrameTransform.NONE)
                    AdaptiveCameraCaptureManager(
                        context = previewView.context,
                        lifecycleOwner = lifecycleOwner,
                        previewView = previewView,
                        customInput = customInput,
                        shouldRemeterFace = { !currentValidationOk },
                        onTelemetryUpdate = { fps, luma, evIndex ->
                            _sensorState.update { state ->
                                if (state.measuredFps == fps &&
                                    state.sceneLuminance == luma &&
                                    state.exposureCompensationEv == evIndex
                                ) {
                                    state
                                } else {
                                    state.copy(
                                        measuredFps = fps,
                                        sceneLuminance = luma,
                                        exposureCompensationEv = evIndex
                                    )
                                }
                            }
                        },
                        onCameraError = { errMsg ->
                            _sensorState.update { state ->
                                state.copy(
                                    sensorError = SensorError.CameraUnavailable(errMsg),
                                    processingStatus = errMsg
                                )
                            }
                        }
                    ).also { manager ->
                        cameraCaptureManager?.stop()
                        cameraCaptureManager = manager
                    }
                } else {
                    activeSdk.config.previewSurfaceProvider = previewView.surfaceProvider
                    try {
                        activeSdk.useCamera(CameraSelection.Front)
                    } catch (e: Exception) {
                        Log.w(TAG, "useCamera(Front) notice: ${e.message}")
                    }
                    null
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
                captureManager?.start()

                startCountdownTimer(targetDuration)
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
            stableIbiHrvList.clear()
            ibiHrvList.clear()
            stableBrList.clear()
            allBrList.clear()
            pulseWaveformBuffer.clear()
            hrvTraceBuffer.clear()
            breathingWaveformBuffer.clear()
            lastPulseTraceTimestamp = Long.MIN_VALUE
            lastBreathingTraceTimestamp = Long.MIN_VALUE
            lastUiUpdateElapsedMs = 0L
            lastHrvEvalElapsedMs = 0L
            lastStatsLogElapsedMs = 0L
            hasNativeSdkHrv = false
            latestPulseBpm = null
            latestPulseConf = null
            latestPulseStable = null
            latestNativeHrvRmssd = null
            latestNativeHrvConf = null
            latestNativeHrvStable = null
            latestIbiEstimate = null
            latestBrBpm = null
            latestBrConf = null
            latestBrStable = null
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

    private fun startCountdownTimer(durationSeconds: Int = SCAN_DURATION_SECONDS) {
        countdownJob?.cancel()
        countdownJob = scope.launch(Dispatchers.Default) {
            for (sec in durationSeconds downTo 1) {
                val elapsed = durationSeconds - sec
                _sensorState.update { state ->
                    val statusText = if (state.validationHint.isNotBlank()) {
                        "${state.validationHint} (${sec}s)"
                    } else {
                        "Measuring physiological signals (${sec}s remaining)..."
                    }

                    state.copy(
                        scanTimeRemainingSeconds = sec,
                        elapsedScanSeconds = elapsed,
                        scanProgress = elapsed.toFloat() / durationSeconds.toFloat(),
                        processingStatus = statusText
                    )
                }
                delay(1000L)
            }

            completeMeasurementSession(durationSeconds = durationSeconds)
        }
    }

    private fun startDemoScan(durationSeconds: Int = SCAN_DURATION_SECONDS) {
        countdownJob?.cancel()
        countdownJob = scope.launch(Dispatchers.Default) {
            // 12.5 Hz (80ms step) off the Main thread for smooth curves without saturating Compose
            val stepMs = 80L
            val ticksPerSecond = 12
            val totalTicks = durationSeconds * ticksPerSecond

            for (tick in 0 until totalTicks) {
                val elapsedSec = tick / ticksPerSecond
                val remSec = (durationSeconds - elapsedSec).coerceAtLeast(1)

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

            completeMeasurementSession(durationSeconds = durationSeconds)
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

    private suspend fun completeMeasurementSession(
        isEarlyStop: Boolean = false,
        durationSeconds: Int = _sensorState.value.scanDurationSeconds
    ) {
        countdownJob?.cancel()
        countdownJob = null

        stopScanningSdk()

        var finalPulse: Int?
        var finalHrv: Int?
        var finalBr: Int?
        var usedNativeHrv: Boolean
        var ibiFinalEstimate: HrvEstimate?
        var nativeFinalConf: Int?
        var nativeFinalStable: Boolean?
        var finalTraceSnapshot: List<SignalSample>
        var pulseSnapshot: List<SignalSample>
        var breathingSnapshot: List<SignalSample>

        synchronized(bufferLock) {
            finalPulse = selectConsolidatedMetric(stablePulseList, allPulseList, latestPulseBpm ?: _sensorState.value.latestReading?.pulseBpm)
            usedNativeHrv = hasNativeSdkHrv || allHrvList.isNotEmpty()
            finalHrv = if (usedNativeHrv) {
                selectConsolidatedMetric(stableHrvList, allHrvList, latestNativeHrvRmssd)
            } else {
                selectConsolidatedMetric(stableIbiHrvList, ibiHrvList, latestIbiEstimate?.rmssdMs)
            }
            ibiFinalEstimate = latestIbiEstimate
            nativeFinalConf = latestNativeHrvConf
            nativeFinalStable = latestNativeHrvStable
            finalBr = selectConsolidatedMetric(stableBrList, allBrList, latestBrBpm ?: _sensorState.value.latestReading?.breathingRateBpm)
            finalTraceSnapshot = if (!usedNativeHrv && finalHrv == null && hrvTraceBuffer.isNotEmpty()) {
                ArrayList(hrvTraceBuffer)
            } else {
                emptyList()
            }
            pulseSnapshot = ArrayList(pulseWaveformBuffer)
            breathingSnapshot = ArrayList(breathingWaveformBuffer)
        }

        // One final IBI evaluation on the complete accumulated trace if nothing consolidated yet
        if (finalHrv == null && finalTraceSnapshot.isNotEmpty() && !_sensorState.value.isDemoMode) {
            ibiFinalEstimate = HrvOpticalEstimator.estimate(finalTraceSnapshot, finalPulse)
            finalHrv = ibiFinalEstimate?.rmssdMs
        }

        val hasAnyMetric = finalPulse != null || finalHrv != null || finalBr != null
        val isHrvFromIbi = !usedNativeHrv && finalHrv != null && !_sensorState.value.isDemoMode
        val finalHrvConf = when {
            usedNativeHrv -> nativeFinalConf ?: _sensorState.value.latestReading?.hrvConfidencePct
            isHrvFromIbi -> ibiFinalEstimate?.confidencePct ?: _sensorState.value.latestReading?.hrvConfidencePct
            else -> _sensorState.value.latestReading?.hrvConfidencePct
        }
        val finalHrvStable = when {
            usedNativeHrv -> nativeFinalStable ?: _sensorState.value.latestReading?.hrvStable
            isHrvFromIbi -> ibiFinalEstimate?.isStable ?: _sensorState.value.latestReading?.hrvStable
            else -> _sensorState.value.latestReading?.hrvStable
        }
        val finalConfidence = _sensorState.value.latestReading?.confidencePct ?: 0

        val completedReading = if (hasAnyMetric) {
            (_sensorState.value.latestReading?.copy(
                pulseBpm = finalPulse,
                hrvRmssdMs = finalHrv,
                breathingRateBpm = finalBr,
                confidencePct = finalConfidence,
                hrvConfidencePct = finalHrvConf,
                hrvStable = finalHrvStable,
                timestamp = System.currentTimeMillis(),
                isDemoData = _sensorState.value.isDemoMode,
                breathingWaveform = breathingSnapshot,
                arterialPressureWaveform = pulseSnapshot,
                isHrvFromWaveformIbi = isHrvFromIbi
            ) ?: VitalsReading(
                pulseBpm = finalPulse,
                hrvRmssdMs = finalHrv,
                breathingRateBpm = finalBr,
                confidencePct = finalConfidence,
                hrvConfidencePct = finalHrvConf,
                hrvStable = finalHrvStable,
                timestamp = System.currentTimeMillis(),
                isDemoData = _sensorState.value.isDemoMode,
                breathingWaveform = breathingSnapshot,
                arterialPressureWaveform = pulseSnapshot,
                isHrvFromWaveformIbi = isHrvFromIbi
            ))
        } else {
            _sensorState.value.latestReading
        }

        val statusMsg = when {
            !hasAnyMetric -> "Scan finished — no stable vitals captured. Check lighting, stillness, and framing."
            isEarlyStop -> "Measurement stopped. Consolidated results ready!"
            else -> "${durationSeconds}-Second measurement complete! Results ready."
        }

        _sensorState.update {
            it.copy(
                isScanning = false,
                isScanComplete = hasAnyMetric,
                hasAttemptedScan = true,
                scanTimeRemainingSeconds = 0,
                scanProgress = if (hasAnyMetric) 1.0f else 0f,
                latestReading = completedReading,
                processingStatus = statusMsg
            )
        }

        if (completedReading != null && hasAnyMetric) {
            onMeasurementCompleted?.invoke(completedReading)
            Log.i(
                TAG,
                "Measurement complete (earlyStop=$isEarlyStop, dur=${durationSeconds}s): pulse=$finalPulse, hrv=$finalHrv (nativeSdk=$usedNativeHrv, ibi=$isHrvFromIbi), br=$finalBr, conf=$finalConfidence%"
            )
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
        var hrvTraceSnapshot: List<SignalSample>? = null
        var curPulseBpm: Int?
        var curPulseConf: Int?
        var curPulseStable: Boolean?
        var curBrBpm: Int?
        var curBrConf: Int?
        var curBrStable: Boolean?
        var curNativeHrvRmssd: Int?
        var curNativeHrvConf: Int?
        var curNativeHrvStable: Boolean?
        var curHasNativeHrv: Boolean
        var curIbiEstimate: HrvEstimate?
        var shouldLogDiag = false
        var diagTraceCount = 0

        val nowElapsed = SystemClock.elapsedRealtime()

        synchronized(bufferLock) {
            pulseRate?.let { m ->
                val bpm = m.value.roundToInt()
                if (bpm in 40..180) {
                    allPulseList.add(bpm)
                    if (m.stable && currentValidationOk) stablePulseList.add(bpm)
                    latestPulseBpm = bpm
                }
                latestPulseConf = confidenceToPercent(m.confidence)
                latestPulseStable = m.stable
            }
            hrv?.let { h ->
                val rmssd = h.rmssd.takeIf { it.isFinite() }?.roundToInt()
                if (rmssd != null && rmssd in 5..300) {
                    hasNativeSdkHrv = true
                    allHrvList.add(rmssd)
                    if (h.stable && currentValidationOk) stableHrvList.add(rmssd)
                    latestNativeHrvRmssd = rmssd
                    latestNativeHrvConf = confidenceToPercent(h.confidence)
                    latestNativeHrvStable = h.stable
                }
            }
            breathingRate?.let { b ->
                val br = b.value.roundToInt()
                if (br in 4..40) {
                    allBrList.add(br)
                    if (b.stable && currentValidationOk) stableBrList.add(br)
                    latestBrBpm = br
                }
                latestBrConf = confidenceToPercent(b.confidence)
                latestBrStable = b.stable
            }

            if (metrics.hasCardio() && metrics.cardio.arterialPressureTraceCount > 0) {
                for (sample in metrics.cardio.arterialPressureTraceList) {
                    if (sample.timestamp > lastPulseTraceTimestamp) {
                        lastPulseTraceTimestamp = sample.timestamp
                        val sigSample = SignalSample(
                            value = sample.value,
                            stable = sample.stable && currentValidationOk,
                            timestamp = sample.timestamp
                        )
                        pulseWaveformBuffer.add(sigSample)
                        if (pulseWaveformBuffer.size > MAX_PULSE_WAVEFORM_POINTS) {
                            pulseWaveformBuffer.removeAt(0)
                        }
                        hrvTraceBuffer.add(sigSample)
                        if (hrvTraceBuffer.size > MAX_HRV_TRACE_POINTS) {
                            hrvTraceBuffer.removeAt(0)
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

            if ((nowElapsed - lastUiUpdateElapsedMs) < UI_EMIT_MIN_INTERVAL_MS) {
                return
            }
            lastUiUpdateElapsedMs = nowElapsed
            pulseSnapshot = ArrayList(pulseWaveformBuffer)
            breathingSnapshot = ArrayList(breathingWaveformBuffer)

            curPulseBpm = latestPulseBpm
            curPulseConf = latestPulseConf
            curPulseStable = latestPulseStable
            curBrBpm = latestBrBpm
            curBrConf = latestBrConf
            curBrStable = latestBrStable
            curNativeHrvRmssd = latestNativeHrvRmssd
            curNativeHrvConf = latestNativeHrvConf
            curNativeHrvStable = latestNativeHrvStable
            curHasNativeHrv = hasNativeSdkHrv
            curIbiEstimate = latestIbiEstimate

            if (!hasNativeSdkHrv && hrvTraceBuffer.size >= 90 && (nowElapsed - lastHrvEvalElapsedMs) >= HRV_EVAL_INTERVAL_MS) {
                lastHrvEvalElapsedMs = nowElapsed
                hrvTraceSnapshot = ArrayList(hrvTraceBuffer)
            }
            if ((nowElapsed - lastStatsLogElapsedMs) >= 5000L) {
                lastStatsLogElapsedMs = nowElapsed
                shouldLogDiag = true
                diagTraceCount = hrvTraceBuffer.size
            }
        }

        // Evaluate optical beat-to-beat HRV outside lock on Dispatchers.Default
        if (hrvTraceSnapshot != null && !curHasNativeHrv) {
            val freshEstimate = HrvOpticalEstimator.estimate(hrvTraceSnapshot, curPulseBpm)
            if (freshEstimate != null) {
                curIbiEstimate = freshEstimate
                synchronized(bufferLock) {
                    latestIbiEstimate = freshEstimate
                    ibiHrvList.add(freshEstimate.rmssdMs)
                    if (freshEstimate.isStable && currentValidationOk) {
                        stableIbiHrvList.add(freshEstimate.rmssdMs)
                    }
                }
            }
        }

        val effectiveHrvRmssd: Int?
        val effectiveHrvConf: Int?
        val effectiveHrvStable: Boolean?
        val isFromWaveformIbi: Boolean

        if (curHasNativeHrv && curNativeHrvRmssd != null) {
            effectiveHrvRmssd = curNativeHrvRmssd
            effectiveHrvConf = curNativeHrvConf
            effectiveHrvStable = curNativeHrvStable
            isFromWaveformIbi = false
        } else if (curIbiEstimate != null) {
            effectiveHrvRmssd = curIbiEstimate?.rmssdMs
            effectiveHrvConf = curIbiEstimate?.confidencePct
            effectiveHrvStable = curIbiEstimate?.isStable
            isFromWaveformIbi = true
        } else {
            effectiveHrvRmssd = null
            effectiveHrvConf = curNativeHrvConf
            effectiveHrvStable = curNativeHrvStable
            isFromWaveformIbi = false
        }

        if (shouldLogDiag) {
            val cardio = if (metrics.hasCardio()) metrics.cardio else null
            val breathing = if (metrics.hasBreathing()) metrics.breathing else null
            Log.d(
                TAG,
                "Live metrics: pulse=$curPulseBpm, br=$curBrBpm, hrv=$effectiveHrvRmssd " +
                    "(native=$curHasNativeHrv, ibi=$isFromWaveformIbi, tracePts=$diagTraceCount) " +
                    "raw=[hasCardio=${metrics.hasCardio()}, prCount=${cardio?.pulseRateCount ?: 0}, " +
                    "aptCount=${cardio?.arterialPressureTraceCount ?: 0}, hrvCount=${cardio?.hrvCount ?: 0}, " +
                    "hasBr=${metrics.hasBreathing()}, brCount=${breathing?.rateCount ?: 0}, " +
                    "brUpperCount=${breathing?.upperTraceCount ?: 0}, brLowerCount=${breathing?.lowerTraceCount ?: 0}, " +
                    "hasFace=${metrics.hasFace()}, val=$currentValidationCodeName]"
            )
        }

        val nonZeroConfidences = listOfNotNull(
            curPulseConf,
            curBrConf,
            effectiveHrvConf?.takeIf { it > 0 }
        )

        val overallConfidence = if (nonZeroConfidences.isNotEmpty()) {
            nonZeroConfidences.average().roundToInt()
        } else {
            listOfNotNull(curPulseConf, effectiveHrvConf, curBrConf)
                .takeIf { it.isNotEmpty() }
                ?.average()
                ?.roundToInt()
                ?: 0
        }

        val reading = VitalsReading(
            pulseBpm = curPulseBpm ?: _sensorState.value.latestReading?.pulseBpm,
            hrvRmssdMs = effectiveHrvRmssd ?: _sensorState.value.latestReading?.hrvRmssdMs,
            breathingRateBpm = curBrBpm ?: _sensorState.value.latestReading?.breathingRateBpm,
            confidencePct = overallConfidence,
            timestamp = System.currentTimeMillis(),
            isDemoData = false,
            pulseConfidencePct = curPulseConf,
            hrvConfidencePct = effectiveHrvConf,
            breathingConfidencePct = curBrConf,
            pulseStable = curPulseStable,
            hrvStable = effectiveHrvStable,
            breathingStable = curBrStable,
            breathingWaveform = breathingSnapshot,
            arterialPressureWaveform = pulseSnapshot,
            isHrvFromWaveformIbi = isFromWaveformIbi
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

        cameraCaptureManager?.stop()
        cameraCaptureManager = null

        metricsJob?.cancel()
        metricsJob = null

        if (!_sensorState.value.isDemoMode && sdk != null) {
            stopJob?.cancel()
            stopJob = scope.launch(Dispatchers.Default) {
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
                    ibiHrvList.isNotEmpty() ||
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
                elapsedScanSeconds = it.scanDurationSeconds,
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
                scanTimeRemainingSeconds = it.scanDurationSeconds,
                elapsedScanSeconds = 0,
                scanProgress = 0f,
                latestReading = null,
                processingStatus = "Demo data cleared"
            )
        }
    }
}
