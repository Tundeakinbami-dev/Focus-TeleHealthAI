package com.focustelehealth.app.ai.model

/**
 * Audit record capturing each AI inference event for user privacy transparency.
 */
data class InferenceAuditEvent(
    val id: String,
    val timestamp: Long,
    val promptTopic: String,
    val language: SupportedLanguage,
    val requestedMode: String,
    val actualSource: InferenceSourceType,
    val success: Boolean,
    val durationMs: Long,
    val details: String
)
