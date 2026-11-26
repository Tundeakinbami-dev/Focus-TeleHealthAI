package com.focustelehealth.app

import com.focustelehealth.app.sensing.SignalQualityAssessor
import com.focustelehealth.app.sensing.SignalSample
import com.focustelehealth.app.sensing.TraceQualityLevel
import com.focustelehealth.app.sensing.WaveformTraceType
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sin

class SignalQualityAssessorTest {

    private fun buildPeriodicSamples(count: Int = 60, stable: Boolean = true): List<SignalSample> {
        val now = 1_000_000L
        return (0 until count).map { i ->
            val t = i * 0.22f
            val v = sin(t) + 0.30f * sin(2f * t - 0.4f)
            SignalSample(value = v, stable = stable, timestamp = now + i * 33L)
        }
    }

    private fun buildJaggedNoisySamples(count: Int = 60): List<SignalSample> {
        val now = 1_000_000L
        return (0 until count).map { i ->
            // Rapid alternating sign flips & spikes simulating motion artifact
            val v = when (i % 4) {
                0 -> 1.8f
                1 -> -1.5f
                2 -> 2.4f
                else -> -2.1f
            }
            SignalSample(value = v, stable = (i % 3 == 0), timestamp = now + i * 33L)
        }
    }

    @Test
    fun cleanPeriodicTraceWithOkValidationReturnsGoodPeriodic() {
        val diagnostic = SignalQualityAssessor.assess(
            traceType = WaveformTraceType.PULSE,
            samples = buildPeriodicSamples(stable = true),
            isScanning = true,
            isValidationOk = true,
            validationCodeName = "OK",
            validationHint = "",
            rateBpm = 72,
            confidencePct = 91,
            metricStable = true,
            elapsedSeconds = 18
        )

        assertEquals(TraceQualityLevel.GOOD_PERIODIC, diagnostic.qualityLevel)
        assertTrue(diagnostic.shapeStats.isSmoothPeriodic)
        assertTrue(diagnostic.likelyCauses.isEmpty())
        assertTrue(diagnostic.isMetricInRange)
    }

    @Test
    fun jaggedTraceWithLowStabilityFlagsNoisyCauses() {
        val diagnostic = SignalQualityAssessor.assess(
            traceType = WaveformTraceType.PULSE,
            samples = buildJaggedNoisySamples(),
            isScanning = true,
            isValidationOk = false,
            validationCodeName = "EXCESSIVE_MOTION",
            validationHint = "Hold still",
            rateBpm = 72,
            confidencePct = 22,
            metricStable = false,
            elapsedSeconds = 14
        )

        assertEquals(TraceQualityLevel.NOISY_UNSTABLE, diagnostic.qualityLevel)
        assertFalse(diagnostic.shapeStats.isSmoothPeriodic)
        assertTrue(diagnostic.likelyCauses.any { it.contains("motion", ignoreCase = true) })
        assertTrue(diagnostic.likelyCauses.any { it.contains("stable: false", ignoreCase = true) })
    }

    @Test
    fun flatNearZeroNoiseDoesNotReportPeriodicPulse() {
        val now = 1_000_000L
        val flatNoise = (0 until 30).map { i ->
            SignalSample(value = if (i % 2 == 0) 0.0001f else -0.0001f, stable = true, timestamp = now + i * 33L)
        }
        val stats = SignalQualityAssessor.analyzeWaveformShape(flatNoise)
        assertFalse(stats.hasSignalVariance)
        assertFalse(stats.isSmoothPeriodic)
    }

    @Test
    fun earlyWarmupWindowReportsAcquiring() {
        val diagnostic = SignalQualityAssessor.assess(
            traceType = WaveformTraceType.BREATHING,
            samples = buildPeriodicSamples(count = 15, stable = true),
            isScanning = true,
            isValidationOk = true,
            validationCodeName = "OK",
            validationHint = "",
            rateBpm = null,
            confidencePct = 15,
            metricStable = null,
            elapsedSeconds = 2
        )

        assertEquals(TraceQualityLevel.ACQUIRING, diagnostic.qualityLevel)
    }

    @Test
    fun outOfRangeMetricIsFlagged() {
        assertFalse(SignalQualityAssessor.isPlausibleInRange(WaveformTraceType.PULSE, 220))
        assertTrue(SignalQualityAssessor.isPlausibleInRange(WaveformTraceType.PULSE, 72))
        assertFalse(SignalQualityAssessor.isPlausibleInRange(WaveformTraceType.BREATHING, 55))
        assertTrue(SignalQualityAssessor.isPlausibleInRange(WaveformTraceType.BREATHING, 16))
    }
}
