package com.focustelehealth.app.domain

/**
 * Informational wellbeing safety rules and symptom checks.
 *
 * Safety Principles:
 * 1. This application is NOT a medical device or diagnostic tool.
 * 2. Does not diagnose diseases, predict emergencies, or contact emergency services automatically.
 * 3. Thresholds are configurable informational reference points, not diagnostic lines.
 * 4. Critical symptoms (chest pain, acute breathing difficulty, signs of stroke) immediately trigger urgent care guidance without waiting for AI inference.
 */
object SafetyAssessment {

    data class ThresholdConfig(
        val lowPulseBpm: Int = 50,
        val highPulseBpm: Int = 100,
        val lowBreathingRate: Int = 10,
        val highBreathingRate: Int = 24,
        val lowSpo2Pct: Int = 95
    )

    enum class UrgencyLevel {
        INFORMATIONAL,
        WARRANTS_ATTENTION,
        EMERGENCY_SEEK_CARE
    }

    data class AssessmentResult(
        val urgencyLevel: UrgencyLevel,
        val indicatorBadge: String,
        val explanation: String,
        val recommendedAction: String,
        val requiresImmediateEmergencyCare: Boolean = false
    )

    fun evaluateSymptoms(
        hasChestPain: Boolean,
        hasSevereBreathingDifficulty: Boolean,
        hasDizzinessOrFainting: Boolean,
        hasSuddenWeaknessOrNumbness: Boolean
    ): AssessmentResult {
        if (hasChestPain || hasSevereBreathingDifficulty || hasSuddenWeaknessOrNumbness) {
            return AssessmentResult(
                urgencyLevel = UrgencyLevel.EMERGENCY_SEEK_CARE,
                indicatorBadge = "Emergency Warning",
                explanation = "Reported symptoms require immediate medical evaluation. Do not rely on an app or wait for an AI response.",
                recommendedAction = "Call your local emergency services (e.g. 911, 999, 112) or go to the nearest emergency room immediately.",
                requiresImmediateEmergencyCare = true
            )
        }

        if (hasDizzinessOrFainting) {
            return AssessmentResult(
                urgencyLevel = UrgencyLevel.WARRANTS_ATTENTION,
                indicatorBadge = "Symptom Advisory",
                explanation = "Dizziness or lightheadedness may occur with fatigue, dehydration, or postural changes.",
                recommendedAction = "Sit or lie down safely, sip water, and consult a healthcare professional if symptoms persist."
            )
        }

        return AssessmentResult(
            urgencyLevel = UrgencyLevel.INFORMATIONAL,
            indicatorBadge = "Routine Wellbeing",
            explanation = "No acute red-flag symptoms reported.",
            recommendedAction = "Continue regular wellbeing check-ins."
        )
    }

    fun evaluateVitalsInformational(
        pulseBpm: Int?,
        breathingRateBpm: Int?,
        spo2Pct: Int?,
        thresholds: ThresholdConfig = ThresholdConfig()
    ): AssessmentResult {
        val concerns = mutableListOf<String>()

        if (pulseBpm != null) {
            if (pulseBpm < thresholds.lowPulseBpm) concerns.add("Pulse is lower than typical reference ($pulseBpm bpm)")
            if (pulseBpm > thresholds.highPulseBpm) concerns.add("Pulse is higher than typical resting reference ($pulseBpm bpm)")
        }

        if (breathingRateBpm != null) {
            if (breathingRateBpm < thresholds.lowBreathingRate) concerns.add("Breathing rate is below reference ($breathingRateBpm br/min)")
            if (breathingRateBpm > thresholds.highBreathingRate) concerns.add("Breathing rate is elevated ($breathingRateBpm br/min)")
        }

        if (spo2Pct != null && spo2Pct < thresholds.lowSpo2Pct) {
            concerns.add("Manual SpO₂ entry is below standard reference ($spo2Pct%)")
        }

        return if (concerns.isNotEmpty()) {
            AssessmentResult(
                urgencyLevel = UrgencyLevel.WARRANTS_ATTENTION,
                indicatorBadge = "Informational Attention",
                explanation = concerns.joinToString(". ") + ". Individual baseline variation, movement, and camera lighting often affect readings.",
                recommendedAction = "Rest for a few minutes in good lighting and repeat the measurement. Consult a physician for persistent unusual readings."
            )
        } else {
            AssessmentResult(
                urgencyLevel = UrgencyLevel.INFORMATIONAL,
                indicatorBadge = "Standard Range",
                explanation = "Observations fall within typical informational reference thresholds.",
                recommendedAction = "Continue gentle routine tracking."
            )
        }
    }
}
