package com.focustelehealth.app.sensing

import android.content.Context
import android.content.ContextWrapper
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Display
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.presagetech.smartspectra.CustomInput
import com.presagetech.smartspectra.FrameSubmissionResult
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/**
 * Pure helper functions for selecting camera FPS ranges and computing adaptive
 * exposure compensation steps from face-region luminance.
 */
object AdaptiveExposureAdvisor {
    const val TARGET_LUMA_LOW = 110
    const val TARGET_LUMA_HIGH = 175

    fun selectOptimalFpsRange(availableRanges: List<Range<Int>>): Range<Int>? {
        val chosen = selectOptimalFpsPair(availableRanges.map { it.lower to it.upper }) ?: return null
        return Range(chosen.first, chosen.second)
    }

    /**
     * Selects the best AE target FPS range for rPPG sensing:
     * 1. Prefer a range with upper >= 30 and lower in 20..26 (e.g. [24, 30]) so the sensor
     *    runs near 30 FPS in good light while allowing slightly longer integration in indoor rooms
     *    without dropping below the SDK's ~25 FPS floor.
     * 2. Next prefer fixed [30, 30] if available.
     * 3. Otherwise prefer the highest upper range with lower >= 15 (avoiding 7–10 FPS drops).
     */
    fun selectOptimalFpsPair(availableRanges: List<Pair<Int, Int>>): Pair<Int, Int>? {
        if (availableRanges.isEmpty()) return null

        val adaptiveHigh = availableRanges
            .filter { it.second >= 30 && it.first in 20..26 }
            .maxByOrNull { it.first * 100 + it.second }
        if (adaptiveHigh != null) return adaptiveHigh

        val fixed30 = availableRanges
            .filter { it.first >= 28 && it.second >= 30 }
            .minByOrNull { it.second - it.first }
        if (fixed30 != null) return fixed30

        val steadyMid = availableRanges
            .filter { it.second >= 24 && it.first >= 15 }
            .maxByOrNull { it.second * 100 + it.first }
        if (steadyMid != null) return steadyMid

        return availableRanges.maxByOrNull { it.second * 100 + it.first }
    }

    /**
     * Computes the next exposure compensation index given the current face-region
     * mean luminance (0..255), current index, and hardware supported range.
     */
    fun computeNextExposureIndex(
        meanLuma: Int,
        currentIndex: Int,
        minIndex: Int,
        maxIndex: Int
    ): Int {
        if (minIndex >= maxIndex) return currentIndex
        val delta = when {
            meanLuma < 75 -> 2
            meanLuma < TARGET_LUMA_LOW -> 1
            meanLuma > 215 -> -2
            meanLuma > TARGET_LUMA_HIGH -> -1
            else -> 0
        }
        return (currentIndex + delta).coerceIn(minIndex, maxIndex)
    }
}

tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}

tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Custom CameraX capture pipeline that feeds upright YUV_420_888 frames to SmartSpectra's
 * [CustomInput] while keeping Auto-Exposure unlocked, metering on the upper-center face region,
 * selecting a high-FPS range, and dynamically stepping exposure compensation to capture room light well.
 */
class AdaptiveCameraCaptureManager(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val previewView: PreviewView,
    private val customInput: CustomInput,
    private val shouldRemeterFace: () -> Boolean,
    private val onTelemetryUpdate: (fps: Int, luma: Int, evIndex: Int) -> Unit,
    private val onCameraError: (String) -> Unit
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var analysisExecutor: ExecutorService? = null
    private var isStopped = false

    private val frameTimestampsMs = ArrayDeque<Long>(48)
    private var lastExposureEvalElapsedMs = 0L
    private var lastMeteringElapsedMs = 0L
    private var currentEvIndex = 0
    private var latestFps = 0
    private var latestLuma = 128

    companion object {
        private const val TAG = "AdaptiveCameraCapture"
        private val TARGET_SIZE = Size(720, 1280)
        private const val EXPOSURE_EVAL_INTERVAL_MS = 450L
        private const val FACE_REMETER_INTERVAL_MS = 4000L
        private const val FACE_CENTER_X = 0.50f
        private const val FACE_CENTER_Y = 0.38f
        private const val FACE_METERING_SIZE = 0.35f
    }

    @OptIn(ExperimentalCamera2Interop::class)
    suspend fun start() {
        isStopped = false
        val provider = awaitCameraProvider()
        if (isStopped) return

        cameraProvider = provider
        val executor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "SmartSpectra-CameraAnalysis").apply { priority = Thread.MAX_PRIORITY }
        }
        analysisExecutor = executor

        val mainExecutor = ContextCompat.getMainExecutor(context)
        suspendCancellableCoroutine { cont ->
            mainExecutor.execute {
                try {
                    if (isStopped) {
                        if (cont.isActive) cont.resume(Unit)
                        return@execute
                    }
                    bindCameraUseCases(provider, executor)
                    if (cont.isActive) cont.resume(Unit)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to bind CameraX use cases", e)
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun bindCameraUseCases(
        provider: ProcessCameraProvider,
        executor: ExecutorService
    ) {
        val availableCameras = provider.availableCameraInfos
        val selector = when {
            availableCameras.any { hasLensFacing(it, CameraSelector.LENS_FACING_FRONT) } ->
                CameraSelector.DEFAULT_FRONT_CAMERA
            availableCameras.isNotEmpty() -> CameraSelector.Builder().build()
            else -> throw IllegalStateException("No camera sensor detected on this device")
        }

        val selectedCameraInfo = selector.filter(availableCameras).firstOrNull()
        val fpsRange = selectedCameraInfo?.let { selectFpsRangeForCamera(it) }
        Log.i(TAG, "Selected camera FPS range=$fpsRange")

        val rotation = resolveDisplayRotation()
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    TARGET_SIZE,
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val analysisBuilder = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setTargetRotation(rotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setImageQueueDepth(6)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .setOutputImageRotationEnabled(true)

        Camera2Interop.Extender(analysisBuilder).apply {
            setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_ON
            )
            setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, false)
            setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                CaptureRequest.CONTROL_AWB_MODE_AUTO
            )
            setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )
            if (fpsRange != null) {
                setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
            }
        }

        val imageAnalysis = analysisBuilder.build().apply {
            setAnalyzer(executor) { imageProxy ->
                processFrame(imageProxy)
            }
        }

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(resolutionSelector)
            .setTargetRotation(rotation)
            .setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY)

        Camera2Interop.Extender(previewBuilder).apply {
            setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_ON
            )
            setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, false)
            setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                CaptureRequest.CONTROL_AWB_MODE_AUTO
            )
            if (fpsRange != null) {
                setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
            }
        }

        val preview = previewBuilder
            .build()
            .apply {
                setSurfaceProvider(previewView.surfaceProvider)
            }

        provider.unbindAll()
        val boundCamera = provider.bindToLifecycle(
            lifecycleOwner,
            selector,
            preview,
            imageAnalysis
        )
        camera = boundCamera
        currentEvIndex = boundCamera.cameraInfo.exposureState.exposureCompensationIndex
        lastMeteringElapsedMs = SystemClock.elapsedRealtime()
        triggerFaceMetering(boundCamera)
    }

    private fun processFrame(imageProxy: ImageProxy) {
        try {
            if (isStopped) return

            val nowMs = SystemClock.elapsedRealtime()
            val fps = updateSlidingFps(nowMs)

            if (nowMs - lastExposureEvalElapsedMs >= EXPOSURE_EVAL_INTERVAL_MS) {
                lastExposureEvalElapsedMs = nowMs
                val luma = estimateFaceRegionLuma(imageProxy)
                latestLuma = luma
                latestFps = fps
                adjustExposureIfNeeded(luma)

                if (shouldRemeterFace() && (nowMs - lastMeteringElapsedMs >= FACE_REMETER_INTERVAL_MS)) {
                    lastMeteringElapsedMs = nowMs
                    camera?.let { cam ->
                        ContextCompat.getMainExecutor(context).execute {
                            if (!isStopped) triggerFaceMetering(cam)
                        }
                    }
                }

                onTelemetryUpdate(fps, luma, currentEvIndex)
            }

            val result = customInput.sendFrame(imageProxy)
            if (result is FrameSubmissionResult.Rejected) {
                Log.w(TAG, "Frame rejected by SmartSpectra: ${result.error}")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Frame processing error: ${e.message}")
        } finally {
            imageProxy.close()
        }
    }

    private fun updateSlidingFps(nowMs: Long): Int {
        frameTimestampsMs.addLast(nowMs)
        while (frameTimestampsMs.isNotEmpty() && nowMs - frameTimestampsMs.first() > 1500L) {
            frameTimestampsMs.removeFirst()
        }
        val count = frameTimestampsMs.size
        if (count < 2) return latestFps
        val spanMs = (frameTimestampsMs.last() - frameTimestampsMs.first()).coerceAtLeast(1L)
        return (((count - 1) * 1000.0) / spanMs).roundToInt().coerceIn(0, 120)
    }

    /**
     * Samples the Y (luminance) plane over the central/upper-center face region
     * to measure how well the face is actually lit without allocating memory.
     */
    private fun estimateFaceRegionLuma(imageProxy: ImageProxy): Int {
        val yPlane = imageProxy.planes.firstOrNull() ?: return latestLuma
        val buffer = yPlane.buffer
        val rowStride = yPlane.rowStride
        val pixelStride = yPlane.pixelStride
        val width = imageProxy.width
        val height = imageProxy.height
        if (width <= 0 || height <= 0) return latestLuma

        val xStart = (width * 0.25f).toInt().coerceIn(0, width - 1)
        val xEnd = (width * 0.75f).toInt().coerceIn(xStart + 1, width)
        val yStart = (height * 0.15f).toInt().coerceIn(0, height - 1)
        val yEnd = (height * 0.65f).toInt().coerceIn(yStart + 1, height)

        var sum = 0L
        var samples = 0
        val step = 8
        val capacity = buffer.capacity()

        var y = yStart
        while (y < yEnd) {
            val rowOffset = y * rowStride
            var x = xStart
            while (x < xEnd) {
                val idx = rowOffset + x * pixelStride
                if (idx in 0 until capacity) {
                    sum += (buffer.get(idx).toInt() and 0xFF)
                    samples++
                }
                x += step
            }
            y += step
        }

        return if (samples > 0) (sum / samples).toInt() else latestLuma
    }

    private fun adjustExposureIfNeeded(meanLuma: Int) {
        val cam = camera ?: return
        val expState = cam.cameraInfo.exposureState
        if (!expState.isExposureCompensationSupported) return

        val range = expState.exposureCompensationRange
        val nextIndex = AdaptiveExposureAdvisor.computeNextExposureIndex(
            meanLuma = meanLuma,
            currentIndex = currentEvIndex,
            minIndex = range.lower,
            maxIndex = range.upper
        )
        if (nextIndex != currentEvIndex) {
            currentEvIndex = nextIndex
            cam.cameraControl.setExposureCompensationIndex(nextIndex)
            Log.d(TAG, "Adjusted AE exposure compensation to $nextIndex (meanLuma=$meanLuma)")
        }
    }

    private fun triggerFaceMetering(cam: Camera) {
        try {
            val point = previewView.meteringPointFactory.createPoint(
                FACE_CENTER_X,
                FACE_CENTER_Y,
                FACE_METERING_SIZE
            )
            val action = FocusMeteringAction.Builder(
                point,
                FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AF
            )
                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                .build()
            cam.cameraControl.startFocusAndMetering(action)
        } catch (e: Exception) {
            Log.d(TAG, "Face metering notice: ${e.message}")
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun selectFpsRangeForCamera(cameraInfo: CameraInfo): Range<Int>? {
        return try {
            val ranges = Camera2CameraInfo.from(cameraInfo)
                .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.toList()
                ?: emptyList()
            AdaptiveExposureAdvisor.selectOptimalFpsRange(ranges)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query FPS ranges: ${e.message}")
            null
        }
    }

    private fun hasLensFacing(info: CameraInfo, lensFacing: Int): Boolean {
        return try {
            info.lensFacing == lensFacing
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveDisplayRotation(): Int {
        val display: Display? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            runCatching { context.display }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager)?.defaultDisplay
        }
        return display?.rotation ?: Surface.ROTATION_0
    }

    private suspend fun awaitCameraProvider(): ProcessCameraProvider =
        suspendCancellableCoroutine { cont ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    try {
                        if (cont.isActive) cont.resume(future.get())
                    } catch (e: Exception) {
                        onCameraError(e.message ?: "Camera provider unavailable")
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                },
                ContextCompat.getMainExecutor(context)
            )
        }

    fun stop() {
        isStopped = true
        val provider = cameraProvider
        cameraProvider = null
        camera = null
        if (provider != null) {
            ContextCompat.getMainExecutor(context).execute {
                runCatching { provider.unbindAll() }
            }
        }
        analysisExecutor?.shutdownNow()
        analysisExecutor = null
    }
}
