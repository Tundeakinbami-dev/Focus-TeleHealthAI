package com.focustelehealth.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.focustelehealth.app.ai.HybridVitalsInterpreter
import com.focustelehealth.app.ai.InferenceAuditRepository
import com.focustelehealth.app.ai.InferenceModeManager
import com.focustelehealth.app.ai.VitalsPromptBuilder
import com.focustelehealth.app.ai.model.InterpretationResult
import com.focustelehealth.app.ai.model.SupportedLanguage
import com.focustelehealth.app.data.local.MeasurementEntity
import com.focustelehealth.app.data.local.UserPreferencesRepository
import com.focustelehealth.app.data.remote.FirestoreSyncManager
import com.focustelehealth.app.data.repository.MeasurementRepository
import com.focustelehealth.app.sensing.SensorState
import com.focustelehealth.app.sensing.VitalsReading
import com.focustelehealth.app.sensing.VitalsSensorManager
import com.focustelehealth.app.ui.components.BottomNavBar
import com.focustelehealth.app.ui.components.ExplainAndActBottomSheet
import com.focustelehealth.app.ui.components.TopAppBarWithLanguage
import com.focustelehealth.app.ui.screens.focussense.FocusSenseScreen
import com.focustelehealth.app.ui.screens.overview.OverviewScreen
import com.focustelehealth.app.ui.screens.privacy.PrivacyCentreScreen
import com.focustelehealth.app.ui.screens.sentinelsafety.SentinelSafetyScreen
import com.focustelehealth.app.ui.screens.signalmonitor.SignalMonitorScreen
import kotlinx.coroutines.launch

@Composable
fun AppNavigation(
    inferenceModeManager: InferenceModeManager,
    auditRepository: InferenceAuditRepository,
    vitalsInterpreter: HybridVitalsInterpreter,
    sensorManager: VitalsSensorManager,
    preferencesRepo: UserPreferencesRepository,
    measurementRepo: MeasurementRepository,
    firestoreSyncManager: FirestoreSyncManager,
    onRequestCameraPermission: () -> Unit
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()

    val currentBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStack?.destination?.route ?: NavDestination.Overview.route

    // Observable states
    val selectedLanguage by preferencesRepo.selectedLanguage.collectAsState()
    val strictOfflineLock by inferenceModeManager.strictOfflineLock.collectAsState()
    val currentInferenceMode by inferenceModeManager.currentMode.collectAsState()
    val sensorState by sensorManager.sensorState.collectAsState()
    val historyList by measurementRepo.getMeasurementsLast7Days().collectAsState(initial = emptyList())

    val onDeviceCount by auditRepository.onDeviceCount.collectAsState()
    val cloudCount by auditRepository.cloudCount.collectAsState()
    val failedCount by auditRepository.failedCount.collectAsState()
    val auditEvents by auditRepository.auditEvents.collectAsState()

    val historyEnabled by preferencesRepo.historyEnabled.collectAsState()
    val firestoreSyncEnabled by preferencesRepo.firestoreSyncEnabled.collectAsState()

    // Explain & Act Sheet state
    var showExplainSheet by remember { mutableStateOf(false) }
    var activeMetricTitle by remember { mutableStateOf("") }
    var activeMetricValue by remember { mutableStateOf("") }
    var activeMetricUnit by remember { mutableStateOf("") }
    var activeMetricConfidence by remember { mutableStateOf<Int?>(null) }
    var latestInterpretation by remember { mutableStateOf<InterpretationResult?>(null) }
    var isLoadingAi by remember { mutableStateOf(false) }

    fun triggerExplainAndAct(title: String, value: String, unit: String, confidence: Int?, customQ: String? = null) {
        activeMetricTitle = title
        activeMetricValue = value
        activeMetricUnit = unit
        activeMetricConfidence = confidence
        showExplainSheet = true
        isLoadingAi = true

        val prompt = VitalsPromptBuilder.buildExplanationPrompt(
            metricName = title,
            metricValue = value,
            unit = unit,
            confidencePct = confidence,
            userQuestion = customQ,
            language = selectedLanguage
        )

        scope.launch {
            val result = vitalsInterpreter.interpretObservation(
                promptTopic = "$title Analysis",
                prompt = prompt,
                language = selectedLanguage
            )
            latestInterpretation = result
            isLoadingAi = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBarWithLanguage(
                selectedLanguage = selectedLanguage,
                onLanguageSelected = { preferencesRepo.setSelectedLanguage(it) },
                currentInferenceMode = currentInferenceMode,
                strictOfflineLockEnabled = strictOfflineLock,
                onOpenPrivacy = { navController.navigate(NavDestination.PrivacyCentre.route) }
            )
        },
        bottomBar = {
            BottomNavBar(
                currentRoute = currentRoute,
                onNavigate = { dest ->
                    navController.navigate(dest.route) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = NavDestination.Overview.route
            ) {
                composable(NavDestination.Overview.route) {
                    OverviewScreen(
                        latestReading = sensorState.latestReading,
                        latestInterpretation = latestInterpretation,
                        inferenceMode = currentInferenceMode,
                        historyList = historyList,
                        onNavigate = { dest -> navController.navigate(dest.route) },
                        onExplainMetric = { title, valStr, unit, conf ->
                            triggerExplainAndAct(title, valStr, unit, conf)
                        },
                        onRequest7DaySummary = {
                            isLoadingAi = true
                            showExplainSheet = true
                            activeMetricTitle = "7-Day Wellness Summary"
                            activeMetricValue = "${historyList.size} readings"
                            activeMetricUnit = "summary"
                            activeMetricConfidence = null

                            val summaryData = "Total measurements: ${historyList.size} over past 7 days."
                            val prompt = VitalsPromptBuilder.build7DaySummaryPrompt(summaryData, selectedLanguage)

                            scope.launch {
                                val result = vitalsInterpreter.interpretObservation(
                                    promptTopic = "7-Day Wellness Summary",
                                    prompt = prompt,
                                    language = selectedLanguage
                                )
                                latestInterpretation = result
                                isLoadingAi = false
                            }
                        }
                    )
                }

                composable(NavDestination.FocusSense.route) {
                    FocusSenseScreen(
                        latestReading = sensorState.latestReading,
                        interpretationResult = latestInterpretation,
                        isLoadingAi = isLoadingAi,
                        onAnalyzeFocusCheckIn = { score, sleep, energy, stress, note ->
                            isLoadingAi = true
                            val prompt = VitalsPromptBuilder.buildFocusSensePrompt(
                                focusScore = score,
                                sleepQuality = sleep,
                                energyLevel = energy,
                                stressLevel = stress,
                                observation = note,
                                latestPulse = sensorState.latestReading?.pulseBpm,
                                latestHrv = sensorState.latestReading?.hrvRmssdMs,
                                language = selectedLanguage
                            )
                            scope.launch {
                                val result = vitalsInterpreter.interpretObservation(
                                    promptTopic = "Focus Sense Check-In",
                                    prompt = prompt,
                                    language = selectedLanguage
                                )
                                latestInterpretation = result
                                isLoadingAi = false
                            }
                        }
                    )
                }

                composable(NavDestination.SentinelSafety.route) {
                    SentinelSafetyScreen(latestReading = sensorState.latestReading)
                }

                composable(NavDestination.SignalMonitor.route) {
                    SignalMonitorScreen(
                        sensorState = sensorState,
                        onStartScan = {
                            if (!sensorState.cameraPermissionGranted) {
                                onRequestCameraPermission()
                            } else {
                                sensorManager.startScanning()
                            }
                        },
                        onStopScan = { sensorManager.stopScanning() },
                        onLoadDemoVitals = { sensorManager.loadDemoVitals() },
                        onClearDemoData = { sensorManager.clearDemoData() },
                        onManualSpo2Change = { sensorManager.setManualSpo2(it) },
                        onExplainMetric = { title, valStr, unit, conf ->
                            triggerExplainAndAct(title, valStr, unit, conf)
                        }
                    )
                }

                composable(NavDestination.PrivacyCentre.route) {
                    PrivacyCentreScreen(
                        currentInferenceMode = currentInferenceMode,
                        strictOfflineLockEnabled = strictOfflineLock,
                        onStrictOfflineLockChanged = { enabled ->
                            inferenceModeManager.setStrictOfflineLock(enabled)
                        },
                        onInferenceModeSelected = { mode ->
                            inferenceModeManager.setInferenceMode(mode)
                        },
                        onDeviceAiCount = onDeviceCount,
                        cloudAiCount = cloudCount,
                        failedAiCount = failedCount,
                        auditEvents = auditEvents,
                        historyEnabled = historyEnabled,
                        onHistoryEnabledChanged = { preferencesRepo.setHistoryEnabled(it) },
                        onClearLocalHistory = {
                            scope.launch { measurementRepo.clearAllHistory() }
                        },
                        firestoreSyncEnabled = firestoreSyncEnabled,
                        onFirestoreSyncEnabledChanged = { preferencesRepo.setFirestoreSyncEnabled(it) },
                        onDeleteRemoteData = {
                            scope.launch { firestoreSyncManager.deleteAllSyncedData() }
                        },
                        appCheckConfigured = true
                    )
                }
            }

            // Modal Sheet for Explain & Act
            if (showExplainSheet) {
                ExplainAndActBottomSheet(
                    metricTitle = activeMetricTitle,
                    metricValue = activeMetricValue,
                    metricUnit = activeMetricUnit,
                    confidencePct = activeMetricConfidence,
                    interpretationResult = latestInterpretation,
                    isLoading = isLoadingAi,
                    onDismiss = { showExplainSheet = false },
                    onAskCustomQuestion = { question ->
                        triggerExplainAndAct(
                            activeMetricTitle,
                            activeMetricValue,
                            activeMetricUnit,
                            activeMetricConfidence,
                            question
                        )
                    }
                )
            }
        }
    }
}
