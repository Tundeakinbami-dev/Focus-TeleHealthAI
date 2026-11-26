package com.focustelehealth.app

import com.focustelehealth.app.sensing.HrvOpticalEstimator
import com.focustelehealth.app.sensing.SignalSample
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp

class HrvOpticalEstimatorTest {

    /**
     * Synthesizes realistic Gaussian-pulse waveforms with known alternating beat intervals
     * (e.g. 810ms / 850ms -> successive diff magnitude 40ms -> theoretical RMSSD = 40ms).
     */
    private fun generateRsaPulseTrace(
        intervalsMs: List<Double>,
        sampleStepMs: Double = 33.3,
        useMicroseconds: Boolean,
        includeDicroticNotch: Boolean = false,
        stable: Boolean = true
    ): List<SignalSample> {
        val peakTimes = mutableListOf(400.0)
        var acc = 400.0
        for (nn in intervalsMs) {
            acc += nn
            peakTimes.add(acc)
        }
        val endMs = acc + 400.0
        val startEpoch = if (useMicroseconds) 1_760_000_000_000_000L else 1_760_000_000_000L
        val samples = mutableListOf<SignalSample>()
        var t = 0.0
        while (t <= endMs) {
            var y = 0.0
            for (pk in peakTimes) {
                val dSystole = t - pk
                y += 1.0 * exp(-(dSystole * dSystole) / (2.0 * 55.0 * 55.0))
                if (includeDicroticNotch) {
                    val dDicrotic = t - (pk + 240.0)
                    y += 0.42 * exp(-(dDicrotic * dDicrotic) / (2.0 * 48.0 * 48.0))
                }
            }
            val ts = startEpoch + if (useMicroseconds) (t * 1000.0).toLong() else t.toLong()
            samples.add(SignalSample(value = y.toFloat(), stable = stable, timestamp = ts))
            t += sampleStepMs
        }
        return samples
    }

    @Test
    fun estimatesAccurateRmssdFromMicrosecondSmartSpectraTrace() {
        // 16 alternating intervals (810ms, 850ms) -> exact successive difference = 40ms
        val intervals = (0 until 16).map { if (it % 2 == 0) 810.0 else 850.0 }
        val trace = generateRsaPulseTrace(
            intervalsMs = intervals,
            sampleStepMs = 33.33,
            useMicroseconds = true,
            includeDicroticNotch = true,
            stable = true
        )

        val est = HrvOpticalEstimator.estimate(trace, observedPulseBpm = 72)
        assertNotNull("Expected valid optical HRV estimate", est)
        assertTrue("Expected RMSSD near 40ms, got ${est!!.rmssdMs}", est.rmssdMs in 30..50)
        assertTrue("Expected stable flag for >=10 clean diffs", est.isStable)
        assertTrue("Expected confidence >= 40%, got ${est.confidencePct}", est.confidencePct in 40..82)
    }

    @Test
    fun estimatesRmssdFromMillisecondTraceWithoutObservedPulse() {
        // Alternating 780ms and 840ms intervals -> successive diff magnitude = 60ms
        val intervals = (0 until 14).map { if (it % 2 == 0) 780.0 else 840.0 }
        val trace = generateRsaPulseTrace(
            intervalsMs = intervals,
            sampleStepMs = 40.0,
            useMicroseconds = false,
            includeDicroticNotch = false,
            stable = true
        )

        val est = HrvOpticalEstimator.estimate(trace, observedPulseBpm = null)
        assertNotNull(est)
        assertTrue("Expected RMSSD near 60ms, got ${est!!.rmssdMs}", est.rmssdMs in 48..72)
    }

    @Test
    fun returnsNullForFlatOrShortTrace() {
        val now = 1_760_000_000_000_000L
        val flatTrace = (0 until 150).map { i ->
            SignalSample(value = 0.00001f, stable = true, timestamp = now + i * 33_333L)
        }
        assertNull(HrvOpticalEstimator.estimate(flatTrace, observedPulseBpm = 70))

        val shortTrace = (0 until 40).map { i ->
            SignalSample(
                value = kotlin.math.sin(i * 0.25f * PI.toFloat()),
                stable = true,
                timestamp = now + i * 33_333L
            )
        }
        assertNull(HrvOpticalEstimator.estimate(shortTrace, observedPulseBpm = 70))
    }
}
