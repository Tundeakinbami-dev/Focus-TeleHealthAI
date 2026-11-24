package com.focustelehealth.app.ai

import com.focustelehealth.app.ai.model.InferenceAuditEvent
import com.focustelehealth.app.ai.model.InferenceSourceType
import com.focustelehealth.app.ai.model.InterpretationResult
import com.focustelehealth.app.ai.model.SupportedLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Core service executing physiological and wellbeing interpretations via Firebase AI Logic Hybrid Inference.
 *
 * Implements:
 * 1. PREFER_ON_DEVICE (attempts local Gemini Nano, falls back to cloud Gemini)
 * 2. ONLY_ON_DEVICE (strict local execution; fails if unavailable)
 * 3. ONLY_IN_CLOUD (cloud Gemini execution)
 * 4. Actual inference source detection via `result.response.inferenceSource`
 * 5. Strict offline lock enforcement and language routing conflict handling
 */
class HybridVitalsInterpreter(
    private val inferenceModeManager: InferenceModeManager,
    private val auditRepository: InferenceAuditRepository
) {
    companion object {
        const val CLOUD_MODEL_NAME = "gemini-2.5-flash"
    }

    private fun inferenceModeLabel(mode: InferenceMode): String {
        return when {
            mode == InferenceMode.ONLY_ON_DEVICE -> "ONLY_ON_DEVICE"
            mode == InferenceMode.ONLY_IN_CLOUD -> "ONLY_IN_CLOUD"
            mode == InferenceMode.PREFER_ON_DEVICE -> "PREFER_ON_DEVICE"
            mode == InferenceMode.PREFER_IN_CLOUD -> "PREFER_IN_CLOUD"
            else -> "UNKNOWN"
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun interpretObservation(
        promptTopic: String,
        prompt: String,
        language: SupportedLanguage
    ): InterpretationResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val strictLock = inferenceModeManager.strictOfflineLock.value
        val routing = LanguageRoutingPolicy.evaluateRouting(language, strictLock)

        // Check if strict lock conflicts with an unvalidated language
        if (routing is LanguageRoutingPolicy.RoutingDecision.ConflictBlocked) {
            val errorResult = InterpretationResult.createError(
                message = routing.reason,
                inferenceSource = "BLOCKED_BY_STRICT_LOCK"
            )
            auditRepository.recordEvent(
                InferenceAuditEvent(
                    id = UUID.randomUUID().toString(),
                    timestamp = System.currentTimeMillis(),
                    promptTopic = promptTopic,
                    language = language,
                    requestedMode = "ONLY_ON_DEVICE",
                    actualSource = InferenceSourceType.UNKNOWN,
                    success = false,
                    durationMs = System.currentTimeMillis() - startTime,
                    details = "Blocked by Strict Offline On-Device Lock: Language ${language.englishName} not supported on-device."
                )
            )
            return@withContext errorResult
        }

        // Determine target Firebase InferenceMode
        val currentAppMode = inferenceModeManager.currentMode.value
        val targetMode = when {
            strictLock -> InferenceMode.ONLY_ON_DEVICE
            routing is LanguageRoutingPolicy.RoutingDecision.RequireCloud -> InferenceMode.ONLY_IN_CLOUD
            currentAppMode == InferenceModeManager.AppInferenceMode.ONLY_ON_DEVICE -> InferenceMode.ONLY_ON_DEVICE
            currentAppMode == InferenceModeManager.AppInferenceMode.ONLY_IN_CLOUD -> InferenceMode.ONLY_IN_CLOUD
            else -> InferenceMode.PREFER_ON_DEVICE
        }

        try {
            // Instantiate Firebase AI Logic hybrid generative model
            val generativeModel = Firebase.ai(backend = GenerativeBackend.googleAI())
                .generativeModel(
                    modelName = CLOUD_MODEL_NAME,
                    onDeviceConfig = OnDeviceConfig(
                        mode = targetMode
                    )
                )

            val response = generativeModel.generateContent(prompt)
            val responseText = response.text ?: ""

            // Inspect actual inference source reported by the Firebase SDK
            val rawSource = try {
                response.inferenceSource
            } catch (e: Throwable) {
                null
            }

            val actualSourceType = when (rawSource?.toString()) {
                "ON_DEVICE" -> InferenceSourceType.ON_DEVICE
                "IN_CLOUD" -> InferenceSourceType.IN_CLOUD
                else -> {
                    if (targetMode == InferenceMode.ONLY_IN_CLOUD) {
                        InferenceSourceType.IN_CLOUD
                    } else if (targetMode == InferenceMode.ONLY_ON_DEVICE) {
                        InferenceSourceType.ON_DEVICE
                    } else {
                        InferenceSourceType.UNKNOWN
                    }
                }
            }

            val result = WellnessResponseParser.parse(
                rawResponse = responseText,
                inferenceSource = actualSourceType.displayName
            )

            val durationMs = System.currentTimeMillis() - startTime
            auditRepository.recordEvent(
                InferenceAuditEvent(
                    id = UUID.randomUUID().toString(),
                    timestamp = System.currentTimeMillis(),
                    promptTopic = promptTopic,
                    language = language,
                    requestedMode = inferenceModeLabel(targetMode),
                    actualSource = actualSourceType,
                    success = true,
                    durationMs = durationMs,
                    details = "Completed in ${durationMs}ms via ${actualSourceType.displayName}."
                )
            )

            result
        } catch (e: Exception) {
            val durationMs = System.currentTimeMillis() - startTime
            val failureMessage = e.localizedMessage ?: "Inference failed"

            auditRepository.recordEvent(
                InferenceAuditEvent(
                    id = UUID.randomUUID().toString(),
                    timestamp = System.currentTimeMillis(),
                    promptTopic = promptTopic,
                    language = language,
                    requestedMode = inferenceModeLabel(targetMode),
                    actualSource = InferenceSourceType.UNKNOWN,
                    success = false,
                    durationMs = durationMs,
                    details = "Execution error: $failureMessage"
                )
            )

            InterpretationResult.createError(
                message = failureMessage,
                inferenceSource = if (strictLock) "ON_DEVICE_UNAVAILABLE" else "EXECUTION_ERROR"
            )
        }
    }
}
