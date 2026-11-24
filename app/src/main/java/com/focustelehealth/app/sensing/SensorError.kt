package com.focustelehealth.app.sensing

/**
 * Specific error conditions encountered by the sensing layer.
 */
sealed class SensorError {
    data object CameraPermissionDenied : SensorError()
    data object ApiKeyMissing : SensorError()
    data class InitializationFailed(val message: String) : SensorError()
    data class CameraUnavailable(val message: String) : SensorError()
    data class ProcessingError(val message: String) : SensorError()
}
