package com.focustelehealth.app.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages operational inference modes and handles the Strict Offline On-Device Lock.
 */
class InferenceModeManager {

    enum class AppInferenceMode(val label: String, val description: String) {
        PREFER_ON_DEVICE("Prefer On-Device", "Attempts local Gemini Nano execution first; falls back to cloud if unavailable."),
        ONLY_ON_DEVICE("Strict On-Device Only", "Executes exclusively on-device. Never falls back to cloud; fails if local model is unavailable."),
        ONLY_IN_CLOUD("Cloud Only", "Executes via cloud-hosted Gemini model for long-context syntheses or multilingual processing.")
    }

    private val _strictOfflineLock = MutableStateFlow(false)
    val strictOfflineLock: StateFlow<Boolean> = _strictOfflineLock.asStateFlow()

    private val _currentMode = MutableStateFlow(AppInferenceMode.PREFER_ON_DEVICE)
    val currentMode: StateFlow<AppInferenceMode> = _currentMode.asStateFlow()

    fun setStrictOfflineLock(enabled: Boolean) {
        _strictOfflineLock.value = enabled
        if (enabled) {
            _currentMode.value = AppInferenceMode.ONLY_ON_DEVICE
        } else {
            _currentMode.value = AppInferenceMode.PREFER_ON_DEVICE
        }
    }

    fun setInferenceMode(mode: AppInferenceMode) {
        if (_strictOfflineLock.value && mode != AppInferenceMode.ONLY_ON_DEVICE) {
            // Strict offline lock prohibits setting cloud-capable modes
            return
        }
        _currentMode.value = mode
    }
}
