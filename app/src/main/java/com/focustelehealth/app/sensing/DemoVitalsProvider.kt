package com.focustelehealth.app.sensing

import kotlin.math.sin

/**
 * Provides clearly labelled synthetic vitals for demonstration, testing, and offline evaluation.
 */
object DemoVitalsProvider {

    const val DEMO_PULSE_BPM = 74
    const val DEMO_HRV_RMSSD_MS = 70
    const val DEMO_BREATHING_RATE_BPM = 15
    const val DEMO_SPO2_PCT = 98

    fun createDemoReading(): VitalsReading {
        val now = System.currentTimeMillis()
        // ~20 Hz periodic pulse wave (~74 bpm = 1.23 Hz)
        val demoPulseWaveform = (0 until 80).map { i ->
            val seconds = i * 0.05f
            val phase = seconds * (2f * Math.PI.toFloat() * (DEMO_PULSE_BPM / 60f))
            val v = (sin(phase) + 0.35f * sin(2f * phase - 0.5f) + 0.12f * sin(3f * phase - 1.0f))
            SignalSample(value = v, stable = true, timestamp = now + (i * 50L))
        }

        // ~10 Hz periodic breathing wave (~15 br/min = 0.25 Hz -> 4s cycle over 12s)
        val demoBreathingWaveform = (0 until 120).map { i ->
            val seconds = i * 0.10f
            val phase = seconds * (2f * Math.PI.toFloat() * (DEMO_BREATHING_RATE_BPM / 60f))
            val v = sin(phase)
            SignalSample(value = v, stable = true, timestamp = now + (i * 100L))
        }

        return VitalsReading(
            pulseBpm = DEMO_PULSE_BPM,
            hrvRmssdMs = DEMO_HRV_RMSSD_MS,
            breathingRateBpm = DEMO_BREATHING_RATE_BPM,
            manualSpo2Pct = DEMO_SPO2_PCT,
            confidencePct = 95,
            timestamp = now,
            isDemoData = true,
            pulseConfidencePct = 95,
            hrvConfidencePct = 92,
            breathingConfidencePct = 96,
            pulseStable = true,
            hrvStable = true,
            breathingStable = true,
            breathingWaveform = demoBreathingWaveform,
            arterialPressureWaveform = demoPulseWaveform
        )
    }
}
