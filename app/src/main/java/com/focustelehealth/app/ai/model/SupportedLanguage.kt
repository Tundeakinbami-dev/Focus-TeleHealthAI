package com.focustelehealth.app.ai.model

/**
 * Languages supported by Focus Telehealth AI.
 *
 * Current Firebase AI Logic on-device documentation validates English (and Korean)
 * for local on-device execution. Yorùbá, Igbo, Hausa, Nigerian Pidgin, French,
 * Spanish, and German route to cloud-hosted Gemini models unless independently verified on-device.
 */
enum class SupportedLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val isEligibleForOnDevice: Boolean
) {
    ENGLISH("en", "English", "English", true),
    YORUBA("yo", "Yorùbá", "Èdè Yorùbá", false),
    IGBO("ig", "Igbo", "Asụsụ Igbo", false),
    HAUSA("ha", "Hausa", "Harshen Hausa", false),
    PIDCIN("pcm", "Nigerian Pidgin", "Naijá Pidgin", false),
    FRENCH("fr", "French", "Français", false),
    SPANISH("es", "Spanish", "Español", false),
    GERMAN("de", "German", "Deutsch", false);

    companion object {
        fun fromCode(code: String): SupportedLanguage {
            return entries.find { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
        }
    }
}
