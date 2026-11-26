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
        assertTrue(prompt.contains("Do NOT estimate, infer, generate, or request blood oxygen saturation"))
    }

    @Test
    fun focusSenseAndSummaryPromptsProhibitSpo2Inference() {
        val focusPrompt = VitalsPromptBuilder.buildFocusSensePrompt(
            focusScore = 7,
            sleepQuality = "Good",
            energyLevel = "Moderate",
            stressLevel = "Calm",
            observation = null,
            latestPulse = 72,
            latestHrv = 64,
            language = SupportedLanguage.ENGLISH
        )
        assertTrue(focusPrompt.contains("Do NOT generate, infer, estimate, or ask for SpO₂"))

        val summaryPrompt = VitalsPromptBuilder.build7DaySummaryPrompt(
            summaryData = "Total measurements: 3 over past 7 days. Avg Pulse: 72 bpm, Avg HRV: 64 ms, Avg Breathing: 15 br/min.",
            language = SupportedLanguage.ENGLISH
        )
        assertTrue(summaryPrompt.contains("Do NOT generate, infer, estimate, compare, or ask for SpO₂"))
    }
}
