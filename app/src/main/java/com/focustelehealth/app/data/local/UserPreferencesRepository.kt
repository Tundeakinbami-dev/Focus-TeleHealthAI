package com.focustelehealth.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.focustelehealth.app.ai.model.SupportedLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages user preferences and privacy settings.
 * Measurement history and Firestore sync are disabled by default.
 */
class UserPreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("focus_user_preferences", Context.MODE_PRIVATE)

    private val _historyEnabled = MutableStateFlow(prefs.getBoolean(KEY_HISTORY_ENABLED, false))
    val historyEnabled: StateFlow<Boolean> = _historyEnabled.asStateFlow()

    private val _firestoreSyncEnabled = MutableStateFlow(prefs.getBoolean(KEY_FIRESTORE_SYNC, false))
    val firestoreSyncEnabled: StateFlow<Boolean> = _firestoreSyncEnabled.asStateFlow()

    private val _selectedLanguage = MutableStateFlow(
        SupportedLanguage.fromCode(prefs.getString(KEY_LANGUAGE, "en") ?: "en")
    )
    val selectedLanguage: StateFlow<SupportedLanguage> = _selectedLanguage.asStateFlow()

    private val _reminderEnabled = MutableStateFlow(prefs.getBoolean(KEY_REMINDER_ENABLED, true))
    val reminderEnabled: StateFlow<Boolean> = _reminderEnabled.asStateFlow()

    fun setHistoryEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HISTORY_ENABLED, enabled).apply()
        _historyEnabled.value = enabled
    }

    fun setFirestoreSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FIRESTORE_SYNC, enabled).apply()
        _firestoreSyncEnabled.value = enabled
    }

    fun setSelectedLanguage(language: SupportedLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
        _selectedLanguage.value = language
    }

    fun setReminderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REMINDER_ENABLED, enabled).apply()
        _reminderEnabled.value = enabled
    }

    companion object {
        private const val KEY_HISTORY_ENABLED = "key_history_enabled"
        private const val KEY_FIRESTORE_SYNC = "key_firestore_sync"
        private const val KEY_LANGUAGE = "key_selected_language"
        private const val KEY_REMINDER_ENABLED = "key_reminder_enabled"
    }
}
