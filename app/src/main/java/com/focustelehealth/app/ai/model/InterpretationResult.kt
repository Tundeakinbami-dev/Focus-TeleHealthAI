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
            val cleanMessage = message.ifBlank {
                "Focus Telehealth AI was unable to complete the analysis at this time."
            }
            val statusBadge = when (inferenceSource) {
                "CONFIG_MISSING" -> "AI Setup Required"
                "BLOCKED_BY_STRICT_LOCK", "ON_DEVICE_UNAVAILABLE" -> "Strict Lock Active"
                else -> "Analysis Unavailable"
            }
            val actions = when (inferenceSource) {
                "CONFIG_MISSING" -> listOf(
                    "Add GEMINI_API_KEY in local.properties or place google-services.json in app/",
                    "Rebuild and reinstall the app after configuring credentials"
                )
                "BLOCKED_BY_STRICT_LOCK", "ON_DEVICE_UNAVAILABLE" -> listOf(
                    "Open Privacy Centre and disable Strict Offline On-Device Lock to permit Cloud Gemini",
                    "Use English if your device has Google AICore (Gemini Nano) installed"
                )
                else -> listOf(
                    "Verify your phone has an active Wi-Fi or mobile data connection",
                    "Tap Retry Analysis or check Recent Inference Events in Privacy Centre"
                )
            }
            return InterpretationResult(
                statusBadge = statusBadge,
                plainMeaning = cleanMessage,
                necessaryActions = actions,
                seekCareWarning = "If you are experiencing severe symptoms such as chest pain or breathing difficulty, seek emergency medical care immediately.",
                measurementLimitations = "This tool is informational and not a diagnostic medical device.",
                inferenceExplanation = "Request could not be processed ($inferenceSource).",
                inferenceSource = inferenceSource,
                isSuccess = false,
                errorMessage = cleanMessage
            )
        }
    }
}
