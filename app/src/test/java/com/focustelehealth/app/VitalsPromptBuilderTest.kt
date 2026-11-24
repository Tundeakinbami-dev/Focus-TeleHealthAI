package com.focustelehealth.app

import com.focustelehealth.app.ai.VitalsPromptBuilder
import com.focustelehealth.app.ai.model.SupportedLanguage
import org.junit.Assert.assertTrue
import org.junit.Test

class VitalsPromptBuilderTest {

    @Test
    fun promptIncludesGuardrailsAndLanguage() {
        val prompt = VitalsPromptBuilder.buildExplanationPrompt(
            metricName = "Heart Rate Variability",
            metricValue = "65",
            unit = "ms",
            confidencePct = 90,
            userQuestion = "How does this compare to resting norms?",
            language = SupportedLanguage.YORUBA
        )

        assertTrue(prompt.contains("Yorùbá"))
        assertTrue(prompt.contains("Do NOT diagnose any disease"))
        assertTrue(prompt.contains("STRICT HEALTH & SAFETY GUARDRAILS"))
        assertTrue(prompt.contains("statusBadge"))
    }
}
