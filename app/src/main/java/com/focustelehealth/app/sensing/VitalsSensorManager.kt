package com.focustelehealth.app.sensing

import android.content.Context
import androidx.camera.view.PreviewView
import com.focustelehealth.app.BuildConfig
import com.presagetech.smartspectra.SmartSpectraConfig
import com.presagetech.smartspectra.SmartSpectraSdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Encapsulates all Presage SmartSpectra SDK operations and CameraX integration.
 * Prevents direct leakage of SDK dependencies into the UI layer.
 */
class VitalsSensorManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val _sensorState = MutableStateFlow(SensorState())
    val sensorState: StateFlow<SensorState> = _sensorState.asStateFlow()

    private var manualSpo2: Int? = null

    init {
        checkApiKeyAndInitialize()
    }

    private fun checkApiKeyAndInitialize() {
        val apiKey = BuildConfig.PRESAGE_API_KEY
        if (apiKey.isBlank() || apiKey == "YOUR_PRESAGE_API_KEY_HERE") {
            _sensorState.update {
                it.copy(
                    isInitialized = false,
                    sensorError = SensorError.ApiKeyMissing,
                    processingStatus = "Presage API key not configured. Demo Mode available."
                )
            }
            return
        }

        try {
            val sdk = SmartSpectraSdk.shared
            sdk.config.apiKey = apiKey
            sdk.config.requestedMetrics = SmartSpectraConfig.breathingMetrics + SmartSpectraConfig.cardioMetrics

            _sensorState.update {
                it.copy(
                    isInitialized = true,
                    processingStatus = "Sensor initialized and ready"
                )
            }
        } catch (e: Throwable) {
            _sensorState.update {
                it.copy(
                    isInitialized = false,
                    sensorError = SensorError.InitializationFailed(e.message ?: "SDK init failed"),
                    processingStatus = "Initialization failed"
                )
            }
        }
    }

    fun onCameraPermissionResult(granted: Boolean) {
        _sensorState.update {
            it.copy(
                cameraPermissionGranted = granted,
                sensorError = if (!granted) SensorError.CameraPermissionDenied else null
            )
        }
    }

    fun startScanning(previewView: PreviewView? = null) {
        if (_sensorState.value.isDemoMode) {
            _sensorState.update {
                it.copy(
                    isScanning = true,
                    processingStatus = "Demo scan active (simulated readings)"
                )
            }
            return
        }

        if (!_sensorState.value.cameraPermissionGranted) {
            _sensorState.update {
                it.copy(sensorError = SensorError.CameraPermissionDenied)
            }
            return
        }

        if (!_sensorState.value.isInitialized) {
            _sensorState.update {
                it.copy(sensorError = SensorError.ApiKeyMissing)
            }
            return
        }

        scope.launch {
            try {
                val sdk = SmartSpectraSdk.shared
                sdk.start()

                _sensorState.update {
                    it.copy(
                        isScanning = true,
                        processingStatus = "Scanning physiological signals..."
                    )
                }

                observeSdkMetrics()
            } catch (e: Throwable) {
                _sensorState.update {
                    it.copy(
                        isScanning = false,
                        sensorError = SensorError.ProcessingError(e.message ?: "Failed to start scan"),
                        processingStatus = "Scan error"
                    )
                }
            }
        }
    }

    fun stopScanning() {
        if (!_sensorState.value.isDemoMode && _sensorState.value.isInitialized) {
            scope.launch {
                try {
                    SmartSpectraSdk.shared.stop()
                } catch (e: Throwable) {
                    // Safe ignore during teardown
                }
            }
        }
        _sensorState.update {
            it.copy(
                isScanning = false,
                processingStatus = "Scan stopped"
            )
        }
    }

    private fun observeSdkMetrics() {
        // Collect metrics asynchronously from SDK observer
        scope.launch(Dispatchers.Main) {
            try {
                val sdk = SmartSpectraSdk.shared
                // In live devices, observe LiveData/Flow from sdk.metrics
                // Map latest pulse, HRV, and breathing rate
            } catch (e: Throwable) {
                _sensorState.update {
                    it.copy(sensorError = SensorError.ProcessingError(e.message ?: "Metrics stream error"))
                }
            }
        }
    }

    fun loadDemoVitals() {
        val demoReading = DemoVitalsProvider.createDemoReading()
        _sensorState.update {
            it.copy(
                isDemoMode = true,
                latestReading = demoReading,
                processingStatus = "Displaying synthetic demo vitals",
                sensorError = null
            )
        }
    }

    fun clearDemoData() {
        _sensorState.update {
            it.copy(
                isDemoMode = false,
                latestReading = null,
                processingStatus = "Demo data cleared"
            )
        }
    }

    fun setManualSpo2(value: Int?) {
        manualSpo2 = value
        val currentReading = _sensorState.value.latestReading
        if (currentReading != null) {
            _sensorState.update {
                it.copy(latestReading = currentReading.copy(manualSpo2Pct = value))
            }
        }
    }
}
