package com.focustelehealth.app.ai.model

import kotlinx.serialization.Serializable

/**
 * Structured response for physiological and wellbeing interpretations.
 * Ensures non-diagnostic, informational framing with safety guardrails.
 */
@Serializable
data class InterpretationResult(
    val statusBadge: String,
    val plainMeaning: String,
    val necessaryActions: List<String>,
    val seekCareWarning: String,
    val measurementLimitations: String,
    val inferenceExplanation: String,
    val inferenceSource: String = "UNKNOWN",
    val timestamp: Long = System.currentTimeMillis(),
    val isSuccess: Boolean = true,
    val errorMessage: String? = null
) {
    companion object {
        fun createError(message: String, inferenceSource: String = "UNKNOWN"): InterpretationResult {
            return InterpretationResult(
                statusBadge = "Interpretation Unavailable",
                plainMeaning = "Focus Telehealth AI was unable to complete the analysis at this time.",
                necessaryActions = listOf("Verify your connection or device settings", "Try repeating the measurement in a well-lit area"),
                seekCareWarning = "If you are experiencing severe symptoms such as chest pain or breathing difficulty, seek emergency medical care immediately.",
                measurementLimitations = "This tool is informational and not a diagnostic medical device.",
                inferenceExplanation = "Request could not be processed ($inferenceSource).",
                inferenceSource = inferenceSource,
                isSuccess = false,
                errorMessage = message
            )
        }
    }
}
