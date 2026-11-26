package com.focustelehealth.app.ai

import com.focustelehealth.app.ai.model.InterpretationResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Validates and parses JSON output from Firebase AI Logic into safe [InterpretationResult] objects.
 * Uses kotlinx.serialization.json to run reliably across both device runtime and JVM unit tests.
 * Handles malformed responses gracefully without application crashes.
 */
object WellnessResponseParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun parse(rawResponse: String, inferenceSource: String): InterpretationResult {
        return try {
            val cleanJson = extractJsonPayload(rawResponse)
            val jsonObject = json.parseToJsonElement(cleanJson).jsonObject

            val statusBadge = jsonObject["statusBadge"]?.jsonPrimitive?.content ?: "Informational Observation"
            val plainMeaning = jsonObject["plainMeaning"]?.jsonPrimitive?.content ?: "Observation processed successfully."

            val actionsList = mutableListOf<String>()
            val actionsArray = jsonObject["necessaryActions"]?.jsonArray
            if (actionsArray != null) {
                for (element in actionsArray) {
                    val item = element.jsonPrimitive.contentOrNull ?: element.toString()
                    if (item.isNotBlank()) actionsList.add(item)
                }
            }
            if (actionsList.isEmpty()) {
                actionsList.add("Take a brief restful pause")
                actionsList.add("Maintain regular hydration")
            }

            val seekCareWarning = jsonObject["seekCareWarning"]?.jsonPrimitive?.content
                ?: "If experiencing chest pain, difficulty breathing, or sudden weakness, contact emergency services immediately."
            val measurementLimitations = jsonObject["measurementLimitations"]?.jsonPrimitive?.content
                ?: "Informational reading only. Camera rPPG is subject to lighting and movement variability."
            val inferenceExplanation = jsonObject["inferenceExplanation"]?.jsonPrimitive?.content
                ?: "Inference executed via $inferenceSource."

            InterpretationResult(
                statusBadge = sanitizeText(statusBadge),
                plainMeaning = sanitizeText(plainMeaning),
                necessaryActions = actionsList.map { sanitizeText(it) },
                seekCareWarning = sanitizeText(seekCareWarning),
                measurementLimitations = sanitizeText(measurementLimitations),
                inferenceExplanation = sanitizeText(inferenceExplanation),
                inferenceSource = inferenceSource,
                timestamp = System.currentTimeMillis(),
                isSuccess = true
            )
        } catch (e: Exception) {
            // Fallback for non-JSON or malformed outputs
            createSafeFallback(rawResponse, inferenceSource)
        }
    }

    private fun extractJsonPayload(text: String): String {
        var trimmed = text.trim()
        if (trimmed.startsWith("```json")) {
            trimmed = trimmed.removePrefix("```json")
        } else if (trimmed.startsWith("```")) {
            trimmed = trimmed.removePrefix("```")
        }
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.removeSuffix("```")
        }
        trimmed = trimmed.trim()
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace != -1 && lastBrace != -1 && lastBrace > firstBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1)
        }
        return trimmed
    }

    private fun sanitizeText(input: String): String {
        return input.trim()
    }

    private fun createSafeFallback(rawResponse: String, inferenceSource: String): InterpretationResult {
        val snippet = if (rawResponse.isNotBlank()) rawResponse.take(280) else "Observation processed."
        return InterpretationResult(
            statusBadge = "Informational Summary",
            plainMeaning = snippet,
            necessaryActions = listOf("Practice calm, paced breathing", "Repeat scan if you were moving"),
            seekCareWarning = "If experiencing acute symptoms, seek immediate emergency medical care.",
            measurementLimitations = "Camera-based sensing provides contextual observations, not diagnostic readings.",
            inferenceExplanation = "Processed via $inferenceSource.",
            inferenceSource = inferenceSource,
            timestamp = System.currentTimeMillis(),
            isSuccess = true
        )
    }
}
