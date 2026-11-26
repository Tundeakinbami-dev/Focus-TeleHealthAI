package com.focustelehealth.app.ai

import com.focustelehealth.app.BuildConfig
import com.focustelehealth.app.ai.model.InferenceAuditEvent
import com.focustelehealth.app.ai.model.InferenceSourceType
import com.focustelehealth.app.ai.model.InterpretationResult
import com.focustelehealth.app.ai.model.SupportedLanguage
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.InferenceSource
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RequestOptions
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Core service executing physiological and wellbeing interpretations via:
 * 1. On-device Gemini Nano (when supported via Firebase AI Logic + AICore)
 * 2. Secure Backend Proxy over HTTPS with optional Firebase App Check tokens (recommended for release)
 * 3. Firebase AI Logic cloud fallback (when google-services.json is configured)
 * 4. Direct Gemini Developer REST API (debug/evaluation fallback via GEMINI_API_KEY in local.properties)
 */
class HybridVitalsInterpreter(
    private val inferenceModeManager: InferenceModeManager,
    private val auditRepository: InferenceAuditRepository,
    private val isFirebaseAvailable: () -> Boolean = { defaultFirebaseAvailable() },
    private val geminiApiKeyProvider: () -> String = { BuildConfig.GEMINI_API_KEY },
    private val aiProxyUrlProvider: () -> String = { BuildConfig.AI_PROXY_URL },
    private val appCheckTokenProvider: suspend () -> String? = { defaultAppCheckToken(isFirebaseAvailable) }
) {
    companion object {
        const val CLOUD_MODEL_NAME = "gemini-3.1-flash-lite"
        private val CLOUD_FALLBACK_MODELS = listOf(
            "gemini-3.1-flash-lite",
            "gemini-3.5-flash-lite",
            "gemini-flash-lite-latest",
            "gemini-3.8-flash"
        )
        private fun geminiRestUrlFor(model: String): String =
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        private const val PLACEHOLDER_GEMINI_KEY = "YOUR_GEMINI_API_KEY_HERE"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private fun defaultFirebaseAvailable(): Boolean {
            return try {
                FirebaseApp.getInstance()
                true
            } catch (_: IllegalStateException) {
                false
            }
        }

        private suspend fun defaultAppCheckToken(firebaseAvailable: () -> Boolean): String? {
            if (!firebaseAvailable()) return null
            return try {
                FirebaseAppCheck.getInstance().getAppCheckToken(false).await().token
            } catch (_: Exception) {
                null
            }
        }

        internal fun buildProxyRequestPayload(
            prompt: String,
            topic: String,
            language: SupportedLanguage
        ): String {
            return buildJsonObject {
                put("prompt", prompt)
                put("topic", topic)
                put("language", language.code)
                put("languageName", language.englishName)
            }.toString()
        }

        internal fun extractProxyResponseText(responseBody: String): String {
            val trimmed = responseBody.trim()
            if (trimmed.isBlank()) {
                throw IllegalStateException("Backend AI proxy returned an empty response.")
            }
            val root = json.parseToJsonElement(trimmed).jsonObject
            root["text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { return it }
            root["result"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { return it }
            if (root.containsKey("statusBadge") && root.containsKey("plainMeaning")) {
                return trimmed
            }
            val errorMsg = root["error"]?.let {
                try {
                    it.jsonObject["message"]?.jsonPrimitive?.contentOrNull ?: it.jsonPrimitive.contentOrNull
                } catch (_: Exception) {
                    it.toString()
                }
            }
            throw IllegalStateException(errorMsg ?: "Backend AI proxy returned unexpected JSON format.")
        }

        /**
         * Extracts generated text from a Gemini Developer REST API JSON response,
         * skipping hidden thinking parts and surfacing API-level errors cleanly.
         */
        internal fun extractGeminiRestText(responseBody: String): String {
            val root = json.parseToJsonElement(responseBody).jsonObject
            val candidates = root["candidates"]?.jsonArray
            if (candidates.isNullOrEmpty()) {
                val blockReason = root["promptFeedback"]
                    ?.jsonObject
                    ?.get("blockReason")
                    ?.jsonPrimitive
                    ?.contentOrNull
                val detail = blockReason ?: "No response candidates returned by Gemini."
                throw IllegalStateException("Gemini API blocked or empty response: $detail")
            }

            val firstCandidate = candidates[0].jsonObject
            val parts = firstCandidate["content"]?.jsonObject?.get("parts")?.jsonArray
            val textBuilder = StringBuilder()
            if (parts != null) {
                for (part in parts) {
                    val partObj = part.jsonObject
                    val isThought = partObj["thought"]?.jsonPrimitive?.booleanOrNull == true
                    if (!isThought) {
                        partObj["text"]?.jsonPrimitive?.contentOrNull?.let { textBuilder.append(it) }
                    }
                }
            }

            val extracted = textBuilder.toString().trim()
            if (extracted.isBlank()) {
                val finishReason = firstCandidate["finishReason"]?.jsonPrimitive?.contentOrNull ?: "UNKNOWN"
                throw IllegalStateException("Gemini API returned empty text (finishReason=$finishReason).")
            }
            return extracted
        }

        internal fun extractGeminiRestErrorMessage(errorBody: String, httpCode: Int): String {
            return try {
                val root = json.parseToJsonElement(errorBody).jsonObject
                val msg = root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: root["error"]?.jsonPrimitive?.contentOrNull
                if (!msg.isNullOrBlank()) "AI API error ($httpCode): $msg" else "AI API returned HTTP $httpCode"
            } catch (_: Exception) {
                "AI API returned HTTP $httpCode"
            }
        }

        internal fun buildGeminiRestPayload(prompt: String): String {
            return buildJsonObject {
                putJsonArray("contents") {
                    addJsonObject {
                        putJsonArray("parts") {
                            addJsonObject { put("text", prompt) }
                        }
                    }
                }
                putJsonObject("generationConfig") {
                    put("temperature", 0.3)
                    put("maxOutputTokens", 2048)
                    put("responseMimeType", "application/json")
                }
            }.toString()
        }
    }

    private fun inferenceModeLabel(mode: InferenceMode): String {
        return when (mode) {
            InferenceMode.ONLY_ON_DEVICE -> "ONLY_ON_DEVICE"
            InferenceMode.ONLY_IN_CLOUD -> "ONLY_IN_CLOUD"
            InferenceMode.PREFER_ON_DEVICE -> "PREFER_ON_DEVICE"
            InferenceMode.PREFER_IN_CLOUD -> "PREFER_IN_CLOUD"
            else -> "UNKNOWN"
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun interpretObservation(
        promptTopic: String,
        prompt: String,
        language: SupportedLanguage,
        forceCloudOnly: Boolean = false
    ): InterpretationResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val strictLock = inferenceModeManager.strictOfflineLock.value
        val routing = LanguageRoutingPolicy.evaluateRouting(language, strictLock)

        // 1. Check strict lock conflicts before doing any model work
        if (routing is LanguageRoutingPolicy.RoutingDecision.ConflictBlocked) {
            return@withContext recordFailure(
                promptTopic = promptTopic,
                language = language,
                requestedMode = "ONLY_ON_DEVICE",
                startTime = startTime,
                errorMessage = routing.reason,
                inferenceSource = "BLOCKED_BY_STRICT_LOCK",
                auditDetails = "Blocked by Strict Offline On-Device Lock: Language ${language.englishName} not supported on-device."
            )
        }

        if (forceCloudOnly && strictLock) {
            val reason = "Strict Offline On-Device Lock is active. Cloud-only 7-day longitudinal summaries are blocked to preserve offline-only privacy."
            return@withContext recordFailure(
                promptTopic = promptTopic,
                language = language,
                requestedMode = "ONLY_ON_DEVICE",
                startTime = startTime,
                errorMessage = reason,
                inferenceSource = "BLOCKED_BY_STRICT_LOCK",
                auditDetails = reason
            )
        }

        // 2. Determine target InferenceMode
        val currentAppMode = inferenceModeManager.currentMode.value
        val targetMode = when {
            strictLock -> InferenceMode.ONLY_ON_DEVICE
            forceCloudOnly -> InferenceMode.ONLY_IN_CLOUD
            routing is LanguageRoutingPolicy.RoutingDecision.RequireCloud -> InferenceMode.ONLY_IN_CLOUD
            currentAppMode == InferenceModeManager.AppInferenceMode.ONLY_ON_DEVICE -> InferenceMode.ONLY_ON_DEVICE
            currentAppMode == InferenceModeManager.AppInferenceMode.ONLY_IN_CLOUD -> InferenceMode.ONLY_IN_CLOUD
            else -> InferenceMode.PREFER_ON_DEVICE
        }
        val requestedLabel = inferenceModeLabel(targetMode)

        val firebaseReady = isFirebaseAvailable()
        val proxyUrl = aiProxyUrlProvider().trim().takeIf { it.isNotBlank() }
        val directApiKey = geminiApiKeyProvider()
            .trim()
            .takeIf { it.isNotBlank() && it != PLACEHOLDER_GEMINI_KEY }

        // Enforce HTTPS if a backend proxy URL is provided
        if (proxyUrl != null && !proxyUrl.startsWith("https://", ignoreCase = true)) {
            val msg = "Security policy blocked insecure AI_PROXY_URL: proxy URL must start with https://"
            return@withContext recordFailure(
                promptTopic = promptTopic,
                language = language,
                requestedMode = requestedLabel,
                startTime = startTime,
                errorMessage = msg,
                inferenceSource = "PROXY_INSECURE_URL",
                auditDetails = msg
            )
        }

        // Strict On-Device Only mode never calls remote proxy or Gemini REST endpoints
        if (targetMode == InferenceMode.ONLY_ON_DEVICE && !firebaseReady) {
            val msg = "Strict On-Device Only mode requires Firebase AI Logic (app/google-services.json) and Google AICore (Gemini Nano), which are unavailable on this device."
            return@withContext recordFailure(
                promptTopic = promptTopic,
                language = language,
                requestedMode = requestedLabel,
                startTime = startTime,
                errorMessage = msg,
                inferenceSource = "ON_DEVICE_UNAVAILABLE",
                auditDetails = msg
            )
        }

        if (targetMode != InferenceMode.ONLY_ON_DEVICE && proxyUrl == null && !firebaseReady && directApiKey == null) {
            val msg = "AI backend not configured. Deploy the backend proxy (AI_PROXY_URL), add app/google-services.json (Firebase AI Logic), or add GEMINI_API_KEY for debug builds."
            return@withContext recordFailure(
                promptTopic = promptTopic,
                language = language,
                requestedMode = requestedLabel,
                startTime = startTime,
                errorMessage = msg,
                inferenceSource = "CONFIG_MISSING",
                auditDetails = msg
            )
        }

        try {
            val (responseText, actualSourceType) = when {
                targetMode == InferenceMode.ONLY_ON_DEVICE -> {
                    executeViaFirebaseAi(prompt, targetMode)
                }
                proxyUrl != null -> {
                    // Prefer secure backend proxy so no API keys ever ship in release APKs
                    executeViaBackendProxy(prompt, promptTopic, language, proxyUrl)
                }
                firebaseReady -> {
                    try {
                        executeViaFirebaseAi(prompt, targetMode)
                    } catch (firebaseEx: Exception) {
                        if (directApiKey != null) {
                            executeViaGeminiRestApi(prompt, directApiKey)
                        } else {
                            throw firebaseEx
                        }
                    }
                }
                else -> {
                    executeViaGeminiRestApi(prompt, directApiKey!!)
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
                    requestedMode = requestedLabel,
                    actualSource = actualSourceType,
                    success = true,
                    durationMs = durationMs,
                    details = "Completed in ${durationMs}ms via ${actualSourceType.displayName}."
                )
            )
            result
        } catch (e: Exception) {
            val failureMessage = formatFailureMessage(e, targetMode)
            val errorSource = when {
                targetMode == InferenceMode.ONLY_ON_DEVICE -> "ON_DEVICE_UNAVAILABLE"
                failureMessage.contains("not configured", ignoreCase = true) -> "CONFIG_MISSING"
                else -> "EXECUTION_ERROR"
            }
            recordFailure(
                promptTopic = promptTopic,
                language = language,
                requestedMode = requestedLabel,
                startTime = startTime,
                errorMessage = failureMessage,
                inferenceSource = errorSource,
                auditDetails = "Execution error: $failureMessage"
            )
        }
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun executeViaFirebaseAi(
        prompt: String,
        targetMode: InferenceMode
    ): Pair<String, InferenceSourceType> {
        val modelConfig = generationConfig {
            temperature = 0.3f
            maxOutputTokens = 2048
            responseMimeType = "application/json"
        }

        val generativeModel = Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(
                modelName = CLOUD_MODEL_NAME,
                generationConfig = modelConfig,
                requestOptions = RequestOptions(timeoutInMillis = 30_000L),
                onDeviceConfig = OnDeviceConfig(
                    mode = targetMode,
                    maxOutputTokens = 512,
                    temperature = 0.3f
                )
            )

        val response = generativeModel.generateContent(prompt)
        val responseText = response.text
            ?: throw IllegalStateException("Firebase AI returned an empty response.")

        val actualSourceType = when (response.inferenceSource) {
            InferenceSource.ON_DEVICE -> InferenceSourceType.ON_DEVICE
            InferenceSource.IN_CLOUD -> InferenceSourceType.IN_CLOUD
            else -> when (targetMode) {
                InferenceMode.ONLY_IN_CLOUD -> InferenceSourceType.IN_CLOUD
                InferenceMode.ONLY_ON_DEVICE -> InferenceSourceType.ON_DEVICE
                else -> InferenceSourceType.UNKNOWN
            }
        }
        return responseText to actualSourceType
    }

    private suspend fun executeViaBackendProxy(
        prompt: String,
        topic: String,
        language: SupportedLanguage,
        proxyUrl: String
    ): Pair<String, InferenceSourceType> {
        val payload = buildProxyRequestPayload(prompt, topic, language)
        val appCheckToken = appCheckTokenProvider()
        var lastException: Exception? = null

        for (attempt in 1..2) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(proxyUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12_000
                    readTimeout = 25_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    if (!appCheckToken.isNullOrBlank()) {
                        setRequestProperty("X-Firebase-AppCheck", appCheckToken)
                    }
                }

                connection.outputStream.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                }

                val statusCode = connection.responseCode
                val bodyStream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
                val responseBody = bodyStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

                if (statusCode in 200..299) {
                    return extractProxyResponseText(responseBody) to InferenceSourceType.IN_CLOUD
                }

                val errMsg = extractGeminiRestErrorMessage(responseBody, statusCode)
                if (statusCode in 400..499 && statusCode != 429) {
                    throw NonRetryableApiException(errMsg)
                }
                lastException = IllegalStateException(errMsg)
                if (attempt < 2) delay(600L)
            } catch (e: NonRetryableApiException) {
                throw IllegalStateException(e.message, e)
            } catch (e: IOException) {
                lastException = e
                if (attempt < 2) delay(600L)
            } finally {
                connection?.disconnect()
            }
        }

        throw lastException ?: IOException("Failed to reach backend AI proxy")
    }

    private suspend fun executeViaGeminiRestApi(
        prompt: String,
        apiKey: String
    ): Pair<String, InferenceSourceType> {
        val payload = buildGeminiRestPayload(prompt)
        var lastException: Exception? = null

        for (modelName in CLOUD_FALLBACK_MODELS) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(geminiRestUrlFor(modelName)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }

                connection.outputStream.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                }

                val statusCode = connection.responseCode
                val bodyStream = if (statusCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }
                val responseBody = bodyStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

                if (statusCode in 200..299) {
                    val text = extractGeminiRestText(responseBody)
                    return text to InferenceSourceType.IN_CLOUD
                }

                val errMsg = extractGeminiRestErrorMessage(responseBody, statusCode)
                if (statusCode == 400 || statusCode == 401 || statusCode == 403) {
                    throw NonRetryableApiException(errMsg)
                }
                lastException = IllegalStateException(errMsg)
            } catch (e: NonRetryableApiException) {
                throw IllegalStateException(e.message, e)
            } catch (e: IOException) {
                lastException = e
                delay(400L)
            } catch (e: IllegalStateException) {
                lastException = e
            } finally {
                connection?.disconnect()
            }
        }

        throw lastException ?: IOException("Failed to connect to Gemini Developer API")
    }

    private class NonRetryableApiException(message: String) : Exception(message)

    private fun recordFailure(
        promptTopic: String,
        language: SupportedLanguage,
        requestedMode: String,
        startTime: Long,
        errorMessage: String,
        inferenceSource: String,
        auditDetails: String
    ): InterpretationResult {
        val durationMs = System.currentTimeMillis() - startTime
        auditRepository.recordEvent(
            InferenceAuditEvent(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                promptTopic = promptTopic,
                language = language,
                requestedMode = requestedMode,
                actualSource = InferenceSourceType.UNKNOWN,
                success = false,
                durationMs = durationMs,
                details = auditDetails
            )
        )
        return InterpretationResult.createError(
            message = errorMessage,
            inferenceSource = inferenceSource
        )
    }

    private fun formatFailureMessage(e: Throwable, targetMode: InferenceMode): String {
        val raw = e.message ?: e.localizedMessage ?: "Unknown inference error"
        return when {
            raw.contains("Default FirebaseApp is not initialized", ignoreCase = true) ->
                "Firebase is not configured (missing app/google-services.json) and no AI_PROXY_URL or GEMINI_API_KEY was found."
            targetMode == InferenceMode.ONLY_ON_DEVICE && (
                raw.contains("AICore", ignoreCase = true) ||
                    raw.contains("on-device", ignoreCase = true) ||
                    raw.contains("not available", ignoreCase = true) ||
                    raw.contains("unsupported", ignoreCase = true) ||
                    raw.contains("Gemini Nano", ignoreCase = true)
                ) ->
                "On-device Gemini Nano (Google AICore) is unavailable on this device ($raw). Disable Strict Offline Lock in Privacy Centre to use Cloud Gemini."
            e is java.net.UnknownHostException || e is java.net.ConnectException ->
                "Unable to reach Cloud AI service. Check your phone's Wi-Fi or mobile data connection."
            e is java.net.SocketTimeoutException ->
                "Request to Cloud AI service timed out. Please retry."
            else -> raw
        }
    }
}
