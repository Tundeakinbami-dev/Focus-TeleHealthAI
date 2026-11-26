package com.focustelehealth.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.focustelehealth.app.ai.HybridVitalsInterpreter
import com.focustelehealth.app.ai.InferenceAuditRepository
import com.focustelehealth.app.ai.InferenceModeManager
import com.focustelehealth.app.data.local.AppDatabase
import com.focustelehealth.app.data.local.UserPreferencesRepository
import com.focustelehealth.app.data.remote.FirestoreSyncManager
import com.focustelehealth.app.data.repository.MeasurementRepository
import com.focustelehealth.app.sensing.VitalsSensorManager
import com.focustelehealth.app.ui.navigation.AppNavigation
import com.focustelehealth.app.ui.theme.FocusTelehealthTheme

class MainActivity : ComponentActivity() {

    private lateinit var inferenceModeManager: InferenceModeManager
    private lateinit var auditRepository: InferenceAuditRepository
    private lateinit var vitalsInterpreter: HybridVitalsInterpreter
    private lateinit var sensorManager: VitalsSensorManager
    private lateinit var preferencesRepo: UserPreferencesRepository
    private lateinit var measurementRepo: MeasurementRepository
    private lateinit var firestoreSyncManager: FirestoreSyncManager

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        sensorManager.onCameraPermissionResult(isGranted)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize core dependencies
        inferenceModeManager = InferenceModeManager()
        auditRepository = InferenceAuditRepository()
        vitalsInterpreter = HybridVitalsInterpreter(inferenceModeManager, auditRepository)
        sensorManager = VitalsSensorManager(this, lifecycleScope)
        preferencesRepo = UserPreferencesRepository(this)

        val database = AppDatabase.getInstance(this)
        measurementRepo = MeasurementRepository(database.measurementDao(), preferencesRepo)
        firestoreSyncManager = FirestoreSyncManager()

        // Automatically persist consolidated 30-second measurement to local Room database
        sensorManager.onMeasurementCompleted = { reading ->
            lifecycleScope.launch {
                measurementRepo.recordReadingIfPermitted(reading)
            }
        }

        // Check camera permission
        val cameraGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        sensorManager.onCameraPermissionResult(cameraGranted)

        // Request notification permission for Android 13+ if enabled
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            FocusTelehealthTheme {
                AppNavigation(
                    inferenceModeManager = inferenceModeManager,
                    auditRepository = auditRepository,
                    vitalsInterpreter = vitalsInterpreter,
                    sensorManager = sensorManager,
                    preferencesRepo = preferencesRepo,
                    measurementRepo = measurementRepo,
                    firestoreSyncManager = firestoreSyncManager,
                    onRequestCameraPermission = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        sensorManager.stopScanning()
        super.onDestroy()
    }
}
