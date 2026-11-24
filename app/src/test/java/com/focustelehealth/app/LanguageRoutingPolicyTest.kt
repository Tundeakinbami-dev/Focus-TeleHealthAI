package com.focustelehealth.app

import com.focustelehealth.app.ai.LanguageRoutingPolicy
import com.focustelehealth.app.ai.model.SupportedLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageRoutingPolicyTest {

    @Test
    fun englishIsEligibleForOnDevice() {
        assertTrue(SupportedLanguage.ENGLISH.isEligibleForOnDevice)

        val decision = LanguageRoutingPolicy.evaluateRouting(
            language = SupportedLanguage.ENGLISH,
            strictOfflineLockEnabled = false
        )
        assertTrue(decision is LanguageRoutingPolicy.RoutingDecision.AllowLocal)
    }

    @Test
    fun nonEnglishRoutesToCloudWhenStrictLockDisabled() {
        val nonEnglishLanguages = listOf(
            SupportedLanguage.YORUBA,
            SupportedLanguage.IGBO,
            SupportedLanguage.HAUSA,
            SupportedLanguage.PIDCIN,
            SupportedLanguage.FRENCH,
            SupportedLanguage.SPANISH,
            SupportedLanguage.GERMAN
        )

        for (lang in nonEnglishLanguages) {
            val decision = LanguageRoutingPolicy.evaluateRouting(
                language = lang,
                strictOfflineLockEnabled = false
            )
            assertTrue(
                "Language ${lang.englishName} should require cloud",
                decision is LanguageRoutingPolicy.RoutingDecision.RequireCloud
            )
        }
    }

    @Test
    fun nonEnglishIsExplicitlyBlockedWhenStrictOfflineLockEnabled() {
        val decision = LanguageRoutingPolicy.evaluateRouting(
            language = SupportedLanguage.YORUBA,
            strictOfflineLockEnabled = true
        )
        assertTrue(
            "Strict lock must block unvalidated local languages without silent cloud fallback",
            decision is LanguageRoutingPolicy.RoutingDecision.ConflictBlocked
        )
    }
}
