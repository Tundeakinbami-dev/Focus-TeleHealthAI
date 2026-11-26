package com.focustelehealth.app.ui.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.focustelehealth.app.BuildConfig
import com.focustelehealth.app.ai.HybridVitalsInterpreter
import com.focustelehealth.app.ai.InferenceAuditRepository
import com.focustelehealth.app.ai.InferenceModeManager
import com.focustelehealth.app.ai.VitalsPromptBuilder
import com.focustelehealth.app.ai.model.InterpretationResult
import com.focustelehealth.app.data.local.MeasurementEntity
import com.focustelehealth.app.data.local.UserPreferencesRepository
import com.focustelehealth.app.data.remote.FirestoreSyncManager
import com.focustelehealth.app.data.repository.MeasurementRepository
import com.focustelehealth.app.sensing.VitalsSensorManager
import com.focustelehealth.app.ui.components.BottomNavBar
import com.focustelehealth.app.ui.components.ExplainAndActBottomSheet
import com.focustelehealth.app.ui.components.TopAppBarWithLanguage
import com.focustelehealth.app.ui.screens.focussense.FocusSenseScreen
import com.focustelehealth.app.ui.screens.overview.OverviewScreen
import com.focustelehealth.app.ui.screens.privacy.PrivacyCentreScreen
import com.focustelehealth.app.ui.screens.sentinelsafety.SentinelSafetyScreen
import com.focustelehealth.app.ui.screens.signalmonitor.SignalMonitorScreen
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.abs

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
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val pages = remember { NavDestination.items }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pages.size })
    val currentRoute by remember(pagerState) {
        derivedStateOf { pages[pagerState.currentPage].route }
    }

    val firebaseConfigured = remember(context) { FirebaseApp.getApps(context).isNotEmpty() }
    val proxyConfigured = remember {
        BuildConfig.AI_PROXY_URL.trim().startsWith("https://", ignoreCase = true)
    }
    val geminiKeyConfigured = remember {
        val key = BuildConfig.GEMINI_API_KEY.trim()
        key.isNotBlank() && key != "YOUR_GEMINI_API_KEY_HERE"
    }

    // Keep only top-bar-level rare-changing settings at Scaffold root so high-frequency
    // sensor ticks and audit updates only recompose the affected page.
    val selectedLanguage by preferencesRepo.selectedLanguage.collectAsState()
    val strictOfflineLock by inferenceModeManager.strictOfflineLock.collectAsState()
    val currentInferenceMode by inferenceModeManager.currentMode.collectAsState()

    // Cached flows scoped down into the pages that actually display them.
    val latestReadingStateFlow = remember(sensorManager, scope) {
        sensorManager.sensorState
            .map { it.latestReading }
            .distinctUntilChanged()
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
                initialValue = sensorManager.sensorState.value.latestReading
            )
    }
    val historyStateFlow = remember(measurementRepo, scope) {
        measurementRepo.getMeasurementsLast7Days()
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
                initialValue = emptyList()
            )
    }

    // Explain & Act Sheet state
    var showExplainSheet by remember { mutableStateOf(false) }
    var activeMetricTitle by remember { mutableStateOf("") }
    var activeMetricValue by remember { mutableStateOf("") }
    var activeMetricUnit by remember { mutableStateOf("") }
    var activeMetricConfidence by remember { mutableStateOf<Int?>(null) }
    var activeCustomQuestion by remember { mutableStateOf<String?>(null) }
    var activeIs7DaySummary by remember { mutableStateOf(false) }
    var latestInterpretation by remember { mutableStateOf<InterpretationResult?>(null) }
    var focusInterpretation by remember { mutableStateOf<InterpretationResult?>(null) }
    var isLoadingAi by remember { mutableStateOf(false) }

    val navigateTo: (NavDestination) -> Unit = remember(pagerState, scope) {
        { dest ->
            val targetIndex = pages.indexOf(dest)
            if (targetIndex >= 0 && targetIndex != pagerState.currentPage) {
                scope.launch {
                    if (abs(targetIndex - pagerState.currentPage) <= 1) {
                        pagerState.animateScrollToPage(
                            page = targetIndex,
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                        )
                    } else {
                        // Snap directly across multi-tab jumps so intermediate tabs do not inflate mid-flight
                        pagerState.scrollToPage(targetIndex)
                    }
                }
            }
        }
    }

    fun triggerExplainAndAct(title: String, value: String, unit: String, confidence: Int?, customQ: String? = null) {
        activeMetricTitle = title
        activeMetricValue = value
        activeMetricUnit = unit
        activeMetricConfidence = confidence
        activeCustomQuestion = customQ
        activeIs7DaySummary = false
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

    fun trigger7DaySummary(historyList: List<MeasurementEntity>) {
        isLoadingAi = true
        showExplainSheet = true
        activeMetricTitle = "7-Day Wellness Summary"
        activeMetricValue = "${historyList.size} readings"
        activeMetricUnit = "summary"
        activeMetricConfidence = null
        activeCustomQuestion = null
        activeIs7DaySummary = true

        val summaryData = if (historyList.isEmpty()) {
            "Total measurements: 0 over past 7 days."
        } else {
            val pulses = historyList.mapNotNull { it.pulseBpm }
            val hrvs = historyList.mapNotNull { it.hrvRmssdMs }
            val breaths = historyList.mapNotNull { it.breathingRateBpm }
            val avgPulse = pulses.takeIf { it.isNotEmpty() }?.average()?.toInt()?.toString() ?: "N/A"
            val avgHrv = hrvs.takeIf { it.isNotEmpty() }?.average()?.toInt()?.toString() ?: "N/A"
            val avgBr = breaths.takeIf { it.isNotEmpty() }?.average()?.toInt()?.toString() ?: "N/A"
            "Total measurements: ${historyList.size} over past 7 days. Avg Pulse: $avgPulse bpm, Avg HRV: $avgHrv ms, Avg Breathing: $avgBr br/min."
        }
        val prompt = VitalsPromptBuilder.build7DaySummaryPrompt(summaryData, selectedLanguage)

        scope.launch {
            val result = vitalsInterpreter.interpretObservation(
                promptTopic = "7-Day Wellness Summary",
                prompt = prompt,
                language = selectedLanguage,
                forceCloudOnly = true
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
                onOpenPrivacy = { navigateTo(NavDestination.PrivacyCentre) }
            )
        },
        bottomBar = {
            BottomNavBar(
                currentRoute = currentRoute,
                onNavigate = navigateTo
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 0,
                key = { pages[it].route },
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                when (pages[pageIndex]) {
                    NavDestination.Overview -> {
                        val latestReading by latestReadingStateFlow.collectAsState()
                        val historyList by historyStateFlow.collectAsState()
                        OverviewScreen(
                            latestReading = latestReading,
                            latestInterpretation = latestInterpretation,
                            inferenceMode = currentInferenceMode,
                            historyList = historyList,
                            onNavigate = navigateTo,
                            onExplainMetric = { title, valStr, unit, conf ->
                                triggerExplainAndAct(title, valStr, unit, conf)
                            },
                            onRequest7DaySummary = { trigger7DaySummary(historyList) }
                        )
                    }

                    NavDestination.FocusSense -> {
                        val latestReading by latestReadingStateFlow.collectAsState()
                        FocusSenseScreen(
                            latestReading = latestReading,
                            interpretationResult = focusInterpretation,
                            isLoadingAi = isLoadingAi,
                            onAnalyzeFocusCheckIn = { score, sleep, energy, stress, note ->
                                isLoadingAi = true
                                val currentReading = sensorManager.sensorState.value.latestReading
                                val prompt = VitalsPromptBuilder.buildFocusSensePrompt(
                                    focusScore = score,
                                    sleepQuality = sleep,
                                    energyLevel = energy,
                                    stressLevel = stress,
                                    observation = note,
                                    latestPulse = currentReading?.pulseBpm,
                                    latestHrv = currentReading?.hrvRmssdMs,
                                    language = selectedLanguage
                                )
                                scope.launch {
                                    val result = vitalsInterpreter.interpretObservation(
                                        promptTopic = "Focus Sense Check-In",
                                        prompt = prompt,
                                        language = selectedLanguage
                                    )
                                    focusInterpretation = result
                                    if (result.isSuccess) {
                                        latestInterpretation = result
                                    }
                                    isLoadingAi = false
                                }
                            }
                        )
                    }

                    NavDestination.SentinelSafety -> {
                        val latestReading by latestReadingStateFlow.collectAsState()
                        SentinelSafetyScreen(latestReading = latestReading)
                    }

                    NavDestination.SignalMonitor -> {
                        val sensorState by sensorManager.sensorState.collectAsState()
                        SignalMonitorScreen(
                            sensorState = sensorState,
                            onStartScan = { previewView ->
                                if (!sensorManager.sensorState.value.cameraPermissionGranted) {
                                    onRequestCameraPermission()
                                } else {
                                    sensorManager.startScanning(previewView)
                                }
                            },
                            onStopScan = { sensorManager.stopScanning() },
                            onLoadDemoVitals = { sensorManager.loadDemoVitals() },
                            onClearDemoData = { sensorManager.clearDemoData() },
                            onManualSpo2Change = { sensorManager.setManualSpo2(it) },
                            onSelectScanDuration = { sensorManager.setScanDurationSeconds(it) },
                            onExplainMetric = { title, valStr, unit, conf ->
                                triggerExplainAndAct(title, valStr, unit, conf)
                            }
                        )
                    }

                    NavDestination.PrivacyCentre -> {
                        val onDeviceCount by auditRepository.onDeviceCount.collectAsState()
                        val cloudCount by auditRepository.cloudCount.collectAsState()
                        val failedCount by auditRepository.failedCount.collectAsState()
                        val auditEvents by auditRepository.auditEvents.collectAsState()
                        val historyEnabled by preferencesRepo.historyEnabled.collectAsState()
                        val firestoreSyncEnabled by preferencesRepo.firestoreSyncEnabled.collectAsState()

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
                            appCheckConfigured = firebaseConfigured,
                            firebaseConfigured = firebaseConfigured,
                            geminiKeyConfigured = geminiKeyConfigured,
                            proxyConfigured = proxyConfigured
                        )
                    }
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
                    },
                    onRetry = {
                        if (activeIs7DaySummary) {
                            trigger7DaySummary(historyStateFlow.value)
                        } else {
                            triggerExplainAndAct(
                                activeMetricTitle,
                                activeMetricValue,
                                activeMetricUnit,
                                activeMetricConfidence,
                                activeCustomQuestion
                            )
                        }
                    }
                )
            }
        }
    }
}
