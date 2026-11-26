package com.focustelehealth.app.sensing

import kotlin.math.abs

enum class WaveformTraceType(val label: String) {
    PULSE("Pulse Wave"),
    BREATHING("Breathing Trace")
}

enum class TraceQualityLevel {
    STANDBY,
    ACQUIRING,
    GOOD_PERIODIC,
    NOISY_UNSTABLE
}

data class WaveformShapeStats(
    val sampleCount: Int,
    val stableRatio: Float,
    val turningPointRatio: Float,
    val maxJumpRatio: Float,
    val hasSignalVariance: Boolean,
    val isSmoothPeriodic: Boolean
)

data class TraceDiagnosticState(
    val qualityLevel: TraceQualityLevel,
    val headline: String,
    val detailMessage: String,
    val likelyCauses: List<String>,
    val operatingRangeSummary: String,
    val confidencePct: Int?,
    val isMetricInRange: Boolean,
    val shapeStats: WaveformShapeStats
)

/**
 * Evaluates live or captured Presage SmartSpectra trace quality against:
 * - Periodicity & smoothness vs jagged/irregular noise
 * - Per-sample `stable` flag & SDK `ValidationStatus`
 * - Confidence progression across the analysis window
 * - Model Card operating ranges (Pulse 40–180 bpm / resting 40–110, Breathing 4–40 br/min, HRV 60s window)
 */
object SignalQualityAssessor {

    const val MODEL_CARDS_URL = "https://smartspectra.presagetech.com/docs/model-cards-and-limitations/"
    private const val MIN_SIGNAL_RANGE = 0.002f

    fun isPlausibleInRange(traceType: WaveformTraceType, rateBpm: Int?): Boolean {
        if (rateBpm == null) return true
        return when (traceType) {
            WaveformTraceType.PULSE -> rateBpm in 40..180
            WaveformTraceType.BREATHING -> rateBpm in 4..40
        }
    }

    fun analyzeWaveformShape(samples: List<SignalSample>): WaveformShapeStats {
        if (samples.isEmpty()) {
            return WaveformShapeStats(
                sampleCount = 0,
                stableRatio = 0f,
                turningPointRatio = 0f,
                maxJumpRatio = 0f,
                hasSignalVariance = false,
                isSmoothPeriodic = false
            )
        }

        val recent = samples.takeLast(60)
        val stableRatio = recent.count { it.stable }.toFloat() / recent.size.toFloat()

        if (recent.size < 6) {
            return WaveformShapeStats(
                sampleCount = recent.size,
                stableRatio = stableRatio,
                turningPointRatio = 0f,
                maxJumpRatio = 0f,
                hasSignalVariance = false,
                isSmoothPeriodic = false
            )
        }

        val values = recent.map { it.value }
        val minVal = values.minOrNull() ?: 0f
        val maxVal = values.maxOrNull() ?: 0f
        val range = maxVal - minVal

        if (range < MIN_SIGNAL_RANGE) {
            return WaveformShapeStats(
                sampleCount = recent.size,
                stableRatio = stableRatio,
                turningPointRatio = 0f,
                maxJumpRatio = 0f,
                hasSignalVariance = false,
                isSmoothPeriodic = false
            )
        }

        var prevDiff = 0f
        var turningPoints = 0
        var comparableDiffs = 0
        var maxAbsDiff = 0f
        val significantSlopeThreshold = range * 0.015f

        for (i in 1 until values.size) {
            val diff = values[i] - values[i - 1]
            val absDiff = abs(diff)
            if (absDiff > maxAbsDiff) {
                maxAbsDiff = absDiff
            }
            if (abs(prevDiff) > significantSlopeThreshold && absDiff > significantSlopeThreshold) {
                comparableDiffs++
                if ((diff > 0f && prevDiff < 0f) || (diff < 0f && prevDiff > 0f)) {
                    turningPoints++
                }
            }
            if (absDiff > significantSlopeThreshold) {
                prevDiff = diff
            }
        }

        val turningPointRatio = if (comparableDiffs > 0) {
            turningPoints.toFloat() / comparableDiffs.toFloat()
        } else {
            0f
        }
        val maxJumpRatio = maxAbsDiff / range
        // Smooth periodic traces change slope smoothly (low turning ratio) without huge sample spikes
        val isSmoothPeriodic = recent.size >= 10 &&
            turningPointRatio <= 0.42f &&
            maxJumpRatio <= 0.65f

        return WaveformShapeStats(
            sampleCount = recent.size,
            stableRatio = stableRatio,
            turningPointRatio = turningPointRatio,
            maxJumpRatio = maxJumpRatio,
            hasSignalVariance = true,
            isSmoothPeriodic = isSmoothPeriodic
        )
    }

    fun assess(
        traceType: WaveformTraceType,
        samples: List<SignalSample>,
        isScanning: Boolean,
        isValidationOk: Boolean,
        validationCodeName: String,
        validationHint: String,
        rateBpm: Int?,
        confidencePct: Int?,
        metricStable: Boolean?,
        elapsedSeconds: Int,
        isDemoMode: Boolean = false
    ): TraceDiagnosticState {
        val rangeSummary = when (traceType) {
            WaveformTraceType.PULSE ->
                "Pulse range: 40–180 bpm (resting 40–110) • Keep face lit, unobstructed & still"
            WaveformTraceType.BREATHING ->
                "Breathing range: 4–40 br/min • Stable camera mount & visible chest required"
        }

        val shape = analyzeWaveformShape(samples)
        val inRange = isPlausibleInRange(traceType, rateBpm)

        if (!isScanning && samples.isEmpty()) {
            return TraceDiagnosticState(
                qualityLevel = TraceQualityLevel.STANDBY,
                headline = "Sensor Standby",
                detailMessage = "Start a scan to capture live periodic ${traceType.label.lowercase()} telemetry.",
                likelyCauses = emptyList(),
                operatingRangeSummary = rangeSummary,
                confidencePct = confidencePct,
                isMetricInRange = inRange,
                shapeStats = shape
            )
        }

        val causes = mutableListOf<String>()
        if (!isDemoMode) {
            when (validationCodeName) {
                "EXCESSIVE_MOTION" -> causes.add("Camera or subject motion detected — hold still or brace phone")
                "TOO_DARK" -> causes.add("Poor lighting — move to brighter, steady, non-flickering light")
                "TOO_BRIGHT" -> causes.add("Overexposed or harsh backlighting — avoid direct glare")
                "NO_FACE_FOUND", "FACE_NOT_FORWARD" -> causes.add("Face occluded or turned away — face camera directly")
                "FACE_NOT_CENTERED", "FACE_TOO_HIGH", "FACE_TOO_LOW", "FACE_TOO_CLOSE", "FACE_TOO_FAR", "FACE_SIZE_OUT_OF_RANGE" ->
                    causes.add(validationHint.ifBlank { "Face framing out of optimal box — center face at arm's length" })
                "CHEST_NOT_VISIBLE" -> causes.add("Chest/upper torso not clearly visible — keep shoulders & chest in frame")
                "FRAME_RATE_TOO_LOW" -> causes.add("Camera frame rate too low — ensure bright lighting and close heavy apps")
                "MULTIPLE_FACES_FOUND" -> causes.add("Multiple faces in view — keep only one person in frame")
            }

            if (metricStable == false || (shape.sampleCount >= 10 && shape.stableRatio < 0.70f)) {
                causes.add("Signal flagged unstable (`stable: false`) due to motion, lighting flicker, or partial occlusion")
            }
            if (shape.sampleCount >= 10 && (!shape.isSmoothPeriodic || !shape.hasSignalVariance)) {
                val baseCause = if (traceType == WaveformTraceType.BREATHING) {
                    "Irregular trace — handheld camera motion or dark/striped clothing disrupts chest motion tracking"
                } else {
                    "Irregular/jagged trace — check camera motion, head movement, chewing, or flickering light"
                }
                causes.add(baseCause)
            }
            if (!inRange) {
                causes.add("Reading outside operating range ($rateBpm) — inspect trace noise before accepting as unusual")
            }
            if (isScanning && elapsedSeconds >= 10 && (confidencePct ?: 0) < 35) {
                causes.add("Confidence remaining low (<35%) after ${elapsedSeconds}s — check lighting and stillness")
            }
        }

        // Initial warm-up window when validation is OK and trace hasn't shown strong noise flags
        val warmingUp = isScanning &&
            (isValidationOk || isDemoMode) &&
            (shape.sampleCount < 10 || (elapsedSeconds < 4 && (confidencePct ?: 0) < 40 && causes.isEmpty()))

        if (warmingUp) {
            return TraceDiagnosticState(
                qualityLevel = TraceQualityLevel.ACQUIRING,
                headline = "Filling Analysis Window",
                detailMessage = "Keep still in steady lighting; confidence rises toward 100% as periodic cycles lock in.",
                likelyCauses = emptyList(),
                operatingRangeSummary = rangeSummary,
                confidencePct = confidencePct,
                isMetricInRange = inRange,
                shapeStats = shape
            )
        }

        val hasQualityProblem = !isDemoMode && (
            causes.isNotEmpty() ||
                (!isValidationOk && isScanning) ||
                metricStable == false ||
                !inRange ||
                (shape.sampleCount >= 10 && !shape.isSmoothPeriodic)
            )

        if (hasQualityProblem) {
            return TraceDiagnosticState(
                qualityLevel = TraceQualityLevel.NOISY_UNSTABLE,
                headline = "Noisy or Unstable Trace — Check Cause",
                detailMessage = "Irregular waveform or non-OK status: check camera motion, subject motion, lighting, or face/chest occlusion before trusting the value.",
                likelyCauses = causes.distinct(),
                operatingRangeSummary = rangeSummary,
                confidencePct = confidencePct,
                isMetricInRange = inRange,
                shapeStats = shape
            )
        }

        return TraceDiagnosticState(
            qualityLevel = TraceQualityLevel.GOOD_PERIODIC,
            headline = if (isScanning) "Clean Periodic Signal" else "Captured Clean Waveform",
            detailMessage = if (traceType == WaveformTraceType.PULSE) {
                "Smoothly repeating pulse peaks aligned with ${rateBpm?.let { "$it bpm" } ?: "heart cadence"}."
            } else {
                "Regular respiratory cycles aligned with ${rateBpm?.let { "$it br/min" } ?: "breathing cadence"}."
            },
            likelyCauses = emptyList(),
            operatingRangeSummary = rangeSummary,
            confidencePct = confidencePct,
            isMetricInRange = inRange,
            shapeStats = shape
        )
    }
}
