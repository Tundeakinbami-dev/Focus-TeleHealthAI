package com.focustelehealth.app.ai

import com.focustelehealth.app.ai.model.SupportedLanguage

/**
 * Centralized policy governing model routing based on selected language and device capabilities.
 *
 * Current Firebase AI Logic documentation validates English for local on-device execution.
 * When Strict Offline On-Device Lock is enabled, non-English requests produce an explicit
 * conflict explanation rather than silently switching languages or falling back to cloud.
 */
object LanguageRoutingPolicy {

    sealed class RoutingDecision {
        data class AllowLocal(val language: SupportedLanguage) : RoutingDecision()
        data class RequireCloud(val language: SupportedLanguage, val reason: String) : RoutingDecision()
        data class ConflictBlocked(val language: SupportedLanguage, val reason: String) : RoutingDecision()
    }

    /**
     * Evaluates whether a language can execute under the requested strict lock constraint.
     */
    fun evaluateRouting(
        language: SupportedLanguage,
        strictOfflineLockEnabled: Boolean
    ): RoutingDecision {
        if (strictOfflineLockEnabled) {
            return if (language.isEligibleForOnDevice) {
                RoutingDecision.AllowLocal(language)
            } else {
                RoutingDecision.ConflictBlocked(
                    language = language,
                    reason = "${language.englishName} (${language.nativeName}) is not currently validated for local on-device inference by Firebase AI Logic. With Strict Offline On-Device Lock active, cloud transmission is blocked to guarantee your privacy."
                )
            }
        }

        // When strict lock is disabled
        return if (language.isEligibleForOnDevice) {
            RoutingDecision.AllowLocal(language)
        } else {
            RoutingDecision.RequireCloud(
                language = language,
                reason = "${language.englishName} is routed to cloud-hosted Gemini model for optimal linguistic accuracy."
            )
        }
    }

    /**
     * Returns a user-facing explanation of why a language is routed to cloud or local.
     */
    fun getLanguageRoutingExplanation(language: SupportedLanguage): String {
        return if (language.isEligibleForOnDevice) {
            "${language.englishName} is eligible for private on-device inference via Gemini Nano when supported by your hardware."
        } else {
            "${language.englishName} (${language.nativeName}) requires cloud processing using Gemini for high-fidelity multilingual translation."
        }
    }
}
