package com.focustelehealth.app.sensing

/**
 * Provides clearly labelled synthetic vitals for demonstration, testing, and offline evaluation.
 *
 * Values:
 * - Pulse: 74 bpm
 * - HRV RMSSD: 70 ms
 * - Breathing rate: 15 breaths/min
 * - SpO₂: 98% (labelled as demo external measurement)
 *
 * These values are strictly labelled with [isDemoData = true] and must never be saved as real observations without explicit user action.
 */
object DemoVitalsProvider {

    const val DEMO_PULSE_BPM = 74
    const val DEMO_HRV_RMSSD_MS = 70
    const val DEMO_BREATHING_RATE_BPM = 15
    const val DEMO_SPO2_PCT = 98

    fun createDemoReading(): VitalsReading {
        return VitalsReading(
            pulseBpm = DEMO_PULSE_BPM,
            hrvRmssdMs = DEMO_HRV_RMSSD_MS,
            breathingRateBpm = DEMO_BREATHING_RATE_BPM,
            manualSpo2Pct = DEMO_SPO2_PCT,
            confidencePct = 95,
            timestamp = System.currentTimeMillis(),
            isDemoData = true
        )
    }
}
