package com.focustelehealth.app.sensing

/**
 * State of physiological sensing observed by the UI layer.
 */
data class SensorState(
    val isInitialized: Boolean = false,
    val isScanning: Boolean = false,
    val processingStatus: String = "Idle",
    val latestReading: VitalsReading? = null,
    val signalQuality: String = "Standby",
    val cameraPermissionGranted: Boolean = false,
    val sensorError: SensorError? = null,
    val isDemoMode: Boolean = false,
    val scanTimeRemainingSeconds: Int = 30,
    val scanProgress: Float = 0f,
    val isScanComplete: Boolean = false,
    val isValidationOk: Boolean = false,
    val validationCodeName: String = "STANDBY",
    val validationHint: String = "",
    val elapsedScanSeconds: Int = 0,
    val scanDurationSeconds: Int = 30,
    val sawLowFrameRateDuringScan: Boolean = false,
    val sawFaceTrackingIssueDuringScan: Boolean = false,
    val measuredFps: Int? = null,
    val sceneLuminance: Int? = null,
    val exposureCompensationEv: Int = 0,
    val hasAttemptedScan: Boolean = false
)
