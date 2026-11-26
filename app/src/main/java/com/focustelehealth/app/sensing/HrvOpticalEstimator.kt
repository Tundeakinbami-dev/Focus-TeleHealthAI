package com.focustelehealth.app.sensing

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class HrvEstimate(
    val rmssdMs: Int,
    val confidencePct: Int,
    val isStable: Boolean,
    val cleanIntervalCount: Int
)

/**
 * Computes time-domain HRV (RMSSD, ms) from live systolic pulse peaks in the authentic
 * SmartSpectra `arterialPressureTrace` signal. Enables HRV measurement concurrently during
 * 30s scans alongside Heart Rate and Breathing Rate before Presage's 60s native HRV window completes.
 */
object HrvOpticalEstimator {

    private const val MIN_SAMPLES = 90
    private const val MIN_NN_INTERVAL_MS = 333.0 // 180 bpm max
    private const val MAX_NN_INTERVAL_MS = 1500.0 // 40 bpm min
    private const val MIN_REFRACTORY_MS = 320.0
    private const val MAX_STEP_JUMP_RATIO = 0.30
    private const val MIN_CLEAN_DIFFS = 6
    private const val STABLE_CLEAN_DIFFS = 10

    fun estimate(
        samples: List<SignalSample>,
        observedPulseBpm: Int? = null
    ): HrvEstimate? {
        if (samples.size < MIN_SAMPLES) return null

        val tsScaleToMs = detectScaleToMillis(samples)
        val timesMs = DoubleArray(samples.size)
        val rawValues = DoubleArray(samples.size)
        var validCount = 0
        var stableSampleCount = 0
        var lastTime = Double.NEGATIVE_INFINITY

        for (sample in samples) {
            if (!sample.value.isFinite()) continue
            val tMs = sample.timestamp.toDouble() * tsScaleToMs
            if (validCount == 0 || tMs > lastTime + 1.0) {
                timesMs[validCount] = tMs
                rawValues[validCount] = sample.value.toDouble()
                lastTime = tMs
                validCount++
                if (sample.stable) stableSampleCount++
            }
        }

        if (validCount < MIN_SAMPLES) return null

        val durationMs = timesMs[validCount - 1] - timesMs[0]
        if (durationMs < 5_000.0) return null

        val dtMedianMs = medianPositiveDelta(timesMs, validCount) ?: return null
        if (dtMedianMs <= 0.0 || dtMedianMs > 120.0) return null

        // Light 3-point zero-phase smoothing preserves pulse morphology while curbing high-freq noise
        val smoothed = DoubleArray(validCount)
        smoothed[0] = rawValues[0]
        for (i in 1 until validCount - 1) {
            smoothed[i] = 0.25 * rawValues[i - 1] + 0.50 * rawValues[i] + 0.25 * rawValues[i + 1]
        }
        smoothed[validCount - 1] = rawValues[validCount - 1]

        // Local moving-average baseline subtraction (~0.9s window) removes respiratory drift
        val halfWin = ((450.0 / dtMedianMs).roundToInt()).coerceIn(4, 30)
        val detrended = DoubleArray(validCount)
        val prefix = DoubleArray(validCount + 1)
        for (i in 0 until validCount) {
            prefix[i + 1] = prefix[i] + smoothed[i]
        }
        var sumSq = 0.0
        for (i in 0 until validCount) {
            val lo = (i - halfWin).coerceAtLeast(0)
            val hi = (i + halfWin).coerceAtMost(validCount - 1)
            val baseline = (prefix[hi + 1] - prefix[lo]) / (hi - lo + 1).toDouble()
            val d = smoothed[i] - baseline
            detrended[i] = d
            sumSq += d * d
        }

        val stdDev = sqrt(sumSq / validCount.toDouble())
        if (!stdDev.isFinite() || stdDev < 1e-4) return null

        val minPeakHeight = 0.20 * stdDev
        val expectedNnMs = observedPulseBpm?.takeIf { it in 40..180 }?.let { 60_000.0 / it.toDouble() }
        val minGapMs = expectedNnMs?.let { (it * 0.55).coerceAtLeast(MIN_REFRACTORY_MS) } ?: MIN_REFRACTORY_MS
        val minNnMs = expectedNnMs?.let { (it * 0.60).coerceAtLeast(MIN_NN_INTERVAL_MS) } ?: MIN_NN_INTERVAL_MS
        val maxNnMs = expectedNnMs?.let { (it * 1.50).coerceAtMost(MAX_NN_INTERVAL_MS) } ?: MAX_NN_INTERVAL_MS

        // Detect systolic maxima with refractory enforcement & sub-sample parabolic refinement
        val peakTimesMs = ArrayList<Double>(validCount / 10 + 4)
        val peakAmplitudes = ArrayList<Double>(validCount / 10 + 4)

        for (i in 1 until validCount - 1) {
            val yPrev = detrended[i - 1]
            val yCurr = detrended[i]
            val yNext = detrended[i + 1]
            if (yCurr > yPrev && yCurr >= yNext && yCurr >= minPeakHeight) {
                val denom = yPrev - 2.0 * yCurr + yNext
                val delta = if (abs(denom) > 1e-9) {
                    ((yPrev - yNext) / (2.0 * denom)).coerceIn(-0.5, 0.5)
                } else {
                    0.0
                }
                val dtLocal = (timesMs[i + 1] - timesMs[i - 1]) * 0.5
                val refinedTime = timesMs[i] + delta * dtLocal

                if (peakTimesMs.isEmpty()) {
                    peakTimesMs.add(refinedTime)
                    peakAmplitudes.add(yCurr)
                } else {
                    val lastIdx = peakTimesMs.lastIndex
                    if (refinedTime - peakTimesMs[lastIdx] < minGapMs) {
                        // Replace weaker candidate within the same systolic complex (e.g. dicrotic bump vs peak)
                        if (yCurr > peakAmplitudes[lastIdx]) {
                            peakTimesMs[lastIdx] = refinedTime
                            peakAmplitudes[lastIdx] = yCurr
                        }
                    } else {
                        peakTimesMs.add(refinedTime)
                        peakAmplitudes.add(yCurr)
                    }
                }
            }
        }

        if (peakTimesMs.size < MIN_CLEAN_DIFFS + 2) return null

        var prevNnMs: Double? = null
        var diffSqSum = 0.0
        var cleanDiffCount = 0
        var validIntervalCount = 0

        for (k in 1 until peakTimesMs.size) {
            val nn = peakTimesMs[k] - peakTimesMs[k - 1]
            if (nn !in minNnMs..maxNnMs) {
                prevNnMs = null
                continue
            }
            validIntervalCount++

            val prev = prevNnMs
            if (prev != null) {
                val maxPair = maxOf(nn, prev)
                if (abs(nn - prev) / maxPair <= MAX_STEP_JUMP_RATIO) {
                    val diff = nn - prev
                    diffSqSum += diff * diff
                    cleanDiffCount++
                }
            }
            prevNnMs = nn
        }

        if (cleanDiffCount < MIN_CLEAN_DIFFS) return null

        val rmssd = sqrt(diffSqSum / cleanDiffCount.toDouble()).roundToInt()
        if (rmssd !in 5..250) return null

        val stableRatio = stableSampleCount.toFloat() / validCount.toFloat()
        val windowCoverage = ((cleanDiffCount - MIN_CLEAN_DIFFS + 1).toFloat() / 24f).coerceIn(0f, 1f)
        // Optical IBI estimate reaches up to ~82%; Presage's 60s native HRV covers 85-100%.
        val rawConfidence = (28f + windowCoverage * 34f + stableRatio * 20f).roundToInt().coerceIn(25, 82)
        val isStable = cleanDiffCount >= STABLE_CLEAN_DIFFS && stableRatio >= 0.55f

        return HrvEstimate(
            rmssdMs = rmssd,
            confidencePct = rawConfidence,
            isStable = isStable,
            cleanIntervalCount = validIntervalCount
        )
    }

    private fun detectScaleToMillis(samples: List<SignalSample>): Double {
        val deltas = LongArray(minOf(samples.size - 1, 32))
        var count = 0
        for (i in 1 until minOf(samples.size, 33)) {
            val d = samples[i].timestamp - samples[i - 1].timestamp
            if (d > 0L) {
                deltas[count++] = d
            }
        }
        val medianDelta = if (count > 0) {
            val slice = deltas.copyOf(count)
            slice.sort()
            slice[count / 2]
        } else {
            0L
        }
        val firstTs = samples.firstOrNull()?.timestamp ?: 0L
        // SmartSpectra MetricsProto emits unix/stream timestamps in microseconds (>= 1000 per frame at <=1000 Hz; >1e14 for Unix epoch us).
        return if (medianDelta >= 1_000L || abs(firstTs) > 100_000_000_000_000L) 0.001 else 1.0
    }

    private fun medianPositiveDelta(timesMs: DoubleArray, size: Int): Double? {
        val sampleLimit = minOf(size - 1, 64)
        val deltas = DoubleArray(sampleLimit)
        var count = 0
        for (i in 1..sampleLimit) {
            val d = timesMs[i] - timesMs[i - 1]
            if (d > 0.0) {
                deltas[count++] = d
            }
        }
        if (count == 0) return null
        val slice = deltas.copyOf(count)
        slice.sort()
        return slice[count / 2]
    }
}
