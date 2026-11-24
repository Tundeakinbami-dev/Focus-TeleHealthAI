package com.focustelehealth.app.sensing

/**
 * Encapsulates a physiological observation snapshot.
 */
data class VitalsReading(
    val pulseBpm: Int?,
    val hrvRmssdMs: Int?,
    val breathingRateBpm: Int?,
    val manualSpo2Pct: Int? = null,
    val confidencePct: Int? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isDemoData: Boolean = false
)
