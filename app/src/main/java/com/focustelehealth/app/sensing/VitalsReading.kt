package com.focustelehealth.app.sensing

/**
 * One sample from a physiological signal waveform.
 *
 * These values represent signal samples, not clinical blood pressure readings.
 */
data class SignalSample(
    val value: Float,
    val stable: Boolean,
    val timestamp: Long
)

/**
 * An expression category estimated by the facial analysis SDK.
 *
 * This is an algorithmic observation, not a definitive statement
 * about a person's emotional or psychological state.
 */
data class ExpressionObservation(
    val type: String,
    val confidencePct: Int,
    val stable: Boolean,
    val timestamp: Long
)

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
    val isDemoData: Boolean = false,

    // Individual confidence values reported by the SDK.
    val pulseConfidencePct: Int? = null,
    val hrvConfidencePct: Int? = null,
    val breathingConfidencePct: Int? = null,

    // Stability indicators for the latest measurements.
    val pulseStable: Boolean? = null,
    val hrvStable: Boolean? = null,
    val breathingStable: Boolean? = null,

    // Signal waveform samples.
    val breathingWaveform: List<SignalSample> = emptyList(),
    val arterialPressureWaveform: List<SignalSample> = emptyList(),

    // SDK-estimated facial expression observations.
    val expressions: List<ExpressionObservation> = emptyList(),

    // True when RMSSD was derived live from optical arterialPressureTrace beats prior to Presage's 60s window
    val isHrvFromWaveformIbi: Boolean = false
)
