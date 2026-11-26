package com.focustelehealth.app

import com.focustelehealth.app.ai.HybridVitalsInterpreter
import com.focustelehealth.app.ai.InferenceAuditRepository
import com.focustelehealth.app.ai.InferenceModeManager
import com.focustelehealth.app.ai.model.SupportedLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HybridVitalsInterpreterTest {

    @Test
    fun missingCredentialsReturnsSetupRequiredError() = runBlocking {
        val modeManager = InferenceModeManager()
        val auditRepo = InferenceAuditRepository()
        val interpreter = HybridVitalsInterpreter(
            inferenceModeManager = modeManager,
            auditRepository = auditRepo,
            isFirebaseAvailable = { false },
            geminiApiKeyProvider = { "" },
            aiProxyUrlProvider = { "" }
        )

        val result = interpreter.interpretObservation(
            promptTopic = "Pulse Analysis",
            prompt = "Test prompt",
            language = SupportedLanguage.ENGLISH
        )

        assertFalse(result.isSuccess)
        assertEquals("CONFIG_MISSING", result.inferenceSource)
        assertEquals("AI Setup Required", result.statusBadge)
        assertTrue(result.plainMeaning.contains("AI_PROXY_URL"))
        assertEquals(1, auditRepo.failedCount.value)
        assertEquals(0, auditRepo.cloudCount.value)
        assertEquals(0, auditRepo.onDeviceCount.value)
    }

    @Test
    fun insecureHttpProxyUrlIsBlocked() = runBlocking {
        val modeManager = InferenceModeManager()
        val auditRepo = InferenceAuditRepository()
        val interpreter = HybridVitalsInterpreter(
            inferenceModeManager = modeManager,
            auditRepository = auditRepo,
            isFirebaseAvailable = { false },
            geminiApiKeyProvider = { "" },
            aiProxyUrlProvider = { "http://insecure.example.com/analyze" }
        )

        val result = interpreter.interpretObservation(
            promptTopic = "Pulse Analysis",
            prompt = "Test prompt",
            language = SupportedLanguage.ENGLISH
        )

        assertFalse(result.isSuccess)
        assertEquals("PROXY_INSECURE_URL", result.inferenceSource)
        assertTrue(result.plainMeaning.contains("https://"))
    }

    @Test
    fun strictLockBlocksNonEnglishCloudSummaryAndProxyEvenWhenProxyConfigured() = runBlocking {
        val modeManager = InferenceModeManager().apply { setStrictOfflineLock(true) }
        val auditRepo = InferenceAuditRepository()
        val interpreter = HybridVitalsInterpreter(
            inferenceModeManager = modeManager,
            auditRepository = auditRepo,
            isFirebaseAvailable = { false },
            geminiApiKeyProvider = { "test-key" },
            aiProxyUrlProvider = { "https://proxy.example.com/analyze" }
        )

        val yorubaResult = interpreter.interpretObservation(
            promptTopic = "Pulse Analysis",
            prompt = "Test prompt",
            language = SupportedLanguage.YORUBA
        )
        assertFalse(yorubaResult.isSuccess)
        assertEquals("BLOCKED_BY_STRICT_LOCK", yorubaResult.inferenceSource)

        val summaryResult = interpreter.interpretObservation(
            promptTopic = "7-Day Wellness Summary",
            prompt = "Test prompt",
            language = SupportedLanguage.ENGLISH,
            forceCloudOnly = true
        )
        assertFalse(summaryResult.isSuccess)
        assertEquals("BLOCKED_BY_STRICT_LOCK", summaryResult.inferenceSource)

        val englishResult = interpreter.interpretObservation(
            promptTopic = "Pulse Analysis",
            prompt = "Test prompt",
            language = SupportedLanguage.ENGLISH
        )
        assertFalse(englishResult.isSuccess)
        assertEquals("ON_DEVICE_UNAVAILABLE", englishResult.inferenceSource)
        assertEquals(3, auditRepo.failedCount.value)
    }

    @Test
    fun proxyPayloadAndResponseExtractionWorkCleanly() {
        val payload = HybridVitalsInterpreter.buildProxyRequestPayload(
            prompt = "Explain 74 bpm",
            topic = "Pulse Rate Analysis",
            language = SupportedLanguage.ENGLISH
        )
        assertTrue(payload.contains("\"prompt\":\"Explain 74 bpm\""))
        assertTrue(payload.contains("\"language\":\"en\""))

        val wrappedText = HybridVitalsInterpreter.extractProxyResponseText(
            """{"text": "{\"statusBadge\":\"Normal\"}", "model": "gemini-3.1-flash-lite"}"""
        )
        assertEquals("""{"statusBadge":"Normal"}""", wrappedText)

        val directJson = """{"statusBadge":"Normal","plainMeaning":"Steady resting pulse."}"""
        assertEquals(directJson, HybridVitalsInterpreter.extractProxyResponseText(directJson))
    }

    @Test
    fun extractGeminiRestTextSkipsThoughtPartsAndReadsJson() {
        val body = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  { "thought": true, "text": "internal reasoning" },
                  { "text": "{\"statusBadge\": \"Balanced\"}" }
                ]
              },
              "finishReason": "STOP"
            }
          ]
        }
        """.trimIndent()

        val extracted = HybridVitalsInterpreter.extractGeminiRestText(body)
        assertEquals("""{"statusBadge": "Balanced"}""", extracted)
    }

    @Test
    fun extractGeminiRestErrorMessageParsesApiError() {
        val errBody = """
        {
          "error": {
            "code": 403,
            "message": "API key not valid. Please pass a valid API key."
          }
        }
        """.trimIndent()

        val msg = HybridVitalsInterpreter.extractGeminiRestErrorMessage(errBody, 403)
        assertTrue(msg.contains("403"))
        assertTrue(msg.contains("API key not valid"))
    }

    @Test
    fun buildGeminiRestPayloadRequestsJsonMode() {
        val payload = HybridVitalsInterpreter.buildGeminiRestPayload("Explain 72 bpm")
        assertTrue(payload.contains("application/json"))
        assertTrue(payload.contains("Explain 72 bpm"))
    }
}
