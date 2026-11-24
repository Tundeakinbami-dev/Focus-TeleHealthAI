package com.focustelehealth.app.ai.model

/**
 * Represents the verified origin of AI execution returned by Firebase AI Logic.
 * This is never inferred from the requested mode; it reflects actual runtime execution.
 */
enum class InferenceSourceType(val displayName: String) {
    ON_DEVICE("On-Device (Gemini Nano)"),
    IN_CLOUD("Cloud (Gemini)"),
    UNKNOWN("Unknown Source");

    companion object {
        fun fromFirebase(source: Any?): InferenceSourceType {
            return when (source?.toString()) {
                "ON_DEVICE" -> ON_DEVICE
                "IN_CLOUD" -> IN_CLOUD
                else -> UNKNOWN
            }
        }
    }
}
