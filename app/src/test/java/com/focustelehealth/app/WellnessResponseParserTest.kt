package com.focustelehealth.app

import com.focustelehealth.app.ai.WellnessResponseParser
import org.junit.Assert.*
import org.junit.Test

class WellnessResponseParserTest {

    @Test
    fun parseValidJsonSuccessfully() {
        val json = """
        {
            "statusBadge": "Balanced Rhythm",
            "plainMeaning": "Your resting pulse and HRV indicate typical cardiovascular equilibrium.",
            "necessaryActions": ["Take a brief stretch", "Drink a glass of water"],
            "seekCareWarning": "Seek care if experiencing sudden acute discomfort.",
            "measurementLimitations": "Camera-based sensing has standard variability.",
            "inferenceExplanation": "Processed locally via Gemini Nano."
        }
        """.trimIndent()

        val result = WellnessResponseParser.parse(json, "On-Device (Gemini Nano)")

        assertTrue(result.isSuccess)
        assertEquals("Balanced Rhythm", result.statusBadge)
        assertEquals(2, result.necessaryActions.size)
        assertEquals("On-Device (Gemini Nano)", result.inferenceSource)
    }

    @Test
    fun parseMarkdownFencedJson() {
        val fenced = """
        ```json
        {
            "statusBadge": "Resting State",
            "plainMeaning": "Observations reflect a calm resting breathing cadence.",
            "necessaryActions": ["Continue gentle work"],
            "seekCareWarning": "Seek immediate help if shortness of breath occurs.",
            "measurementLimitations": "Informational only.",
            "inferenceExplanation": "Cloud Gemini inference."
        }
        ```
        """.trimIndent()

        val result = WellnessResponseParser.parse(fenced, "Cloud (Gemini)")
        assertTrue(result.isSuccess)
        assertEquals("Resting State", result.statusBadge)
    }

    @Test
    fun handleMalformedOutputWithoutCrashing() {
        val malformed = "I am an AI assistant. Your vitals are looking steady today."

        val result = WellnessResponseParser.parse(malformed, "On-Device")
        assertTrue(result.isSuccess)
        assertNotNull(result.plainMeaning)
        assertTrue(result.necessaryActions.isNotEmpty())
    }
}
