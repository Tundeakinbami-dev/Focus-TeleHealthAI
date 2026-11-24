package com.focustelehealth.app.sensing

/**
 * State of physiological sensing observed by the UI layer.
 */
data class SensorState(
    val isInitialized: Boolean = false,
    val isScanning: Boolean = false,
    val processingStatus: String = "Idle",
    val latestReading: VitalsReading? = null,
    val signalQuality: String = "Good",
    val cameraPermissionGranted: Boolean = false,
    val sensorError: SensorError? = null,
    val isDemoMode: Boolean = false
)
