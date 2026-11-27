package com.focustelehealth.app.ui.screens.signalmonitor

import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.focustelehealth.app.sensing.SensorState
import com.focustelehealth.app.sensing.SignalQualityAssessor
import com.focustelehealth.app.sensing.WaveformTraceType
import com.focustelehealth.app.sensing.findActivity
import com.focustelehealth.app.ui.components.DemoBadge
import com.focustelehealth.app.ui.components.LiveSignalGraph
import com.focustelehealth.app.ui.components.MetricCard
import com.focustelehealth.app.ui.theme.*

@Composable
fun SignalMonitorScreen(
    sensorState: SensorState,
    onStartScan: (PreviewView) -> Unit,
    onStopScan: () -> Unit,
    onLoadDemoVitals: () -> Unit,
    onClearDemoData: () -> Unit,
    onExplainMetric: (title: String, value: String, unit: String, confidence: Int?) -> Unit,
    onSelectScanDuration: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    // Gently boost screen brightness during live camera scans to act as an even front fill-light
    // for face detection and rPPG capture, restoring the user's setting as soon as scanning ends.
    DisposableEffect(sensorState.isScanning, sensorState.isDemoMode) {
        val activity = context.findActivity()
        val window = activity?.window
        val previousBrightness = window?.attributes?.screenBrightness
        if (window != null && sensorState.isScanning && !sensorState.isDemoMode) {
            val lp = window.attributes
            if (lp.screenBrightness < 0.85f) {
                lp.screenBrightness = 0.85f
                window.attributes = lp
            }
        }
        onDispose {
            if (window != null && previousBrightness != null) {
                val lp = window.attributes
                if (lp.screenBrightness != previousBrightness) {
                    lp.screenBrightness = previousBrightness
                    window.attributes = lp
                }
            }
        }
    }

    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }

    var selectedTraceType by remember { mutableStateOf(WaveformTraceType.PULSE) }
    var userLockedTraceTab by remember { mutableStateOf(false) }
    var showModelCardDetails by remember { mutableStateOf(false) }

    val pulseSamples = sensorState.latestReading?.arterialPressureWaveform ?: emptyList()
    val breathingSamples = sensorState.latestReading?.breathingWaveform ?: emptyList()

    // Smart default: if Pulse trace hasn't emitted yet during a live scan while Chest Breathing trace IS live,
    // display the authentic Breathing trace automatically unless user explicitly chose a tab.
    LaunchedEffect(pulseSamples.isEmpty(), breathingSamples.isNotEmpty(), userLockedTraceTab) {
        if (!userLockedTraceTab) {
            selectedTraceType = if (pulseSamples.isNotEmpty() || breathingSamples.isEmpty()) {
                WaveformTraceType.PULSE
            } else {
                WaveformTraceType.BREATHING
            }
        }
    }

    val activeSamples = if (selectedTraceType == WaveformTraceType.PULSE) pulseSamples else breathingSamples
    val activeRate = if (selectedTraceType == WaveformTraceType.PULSE) {
        sensorState.latestReading?.pulseBpm
    } else {
        sensorState.latestReading?.breathingRateBpm
    }
    val activeConfidence = if (selectedTraceType == WaveformTraceType.PULSE) {
        sensorState.latestReading?.pulseConfidencePct ?: sensorState.latestReading?.confidencePct
    } else {
        sensorState.latestReading?.breathingConfidencePct ?: sensorState.latestReading?.confidencePct
    }
    val activeStable = if (selectedTraceType == WaveformTraceType.PULSE) {
        sensorState.latestReading?.pulseStable
    } else {
        sensorState.latestReading?.breathingStable
    }

    val traceDiagnostic = remember(
        selectedTraceType,
        activeSamples,
        sensorState.isScanning,
        sensorState.isValidationOk,
        sensorState.validationCodeName,
        sensorState.validationHint,
        activeRate,
        activeConfidence,
        activeStable,
        sensorState.elapsedScanSeconds,
        sensorState.isDemoMode
    ) {
        SignalQualityAssessor.assess(
            traceType = selectedTraceType,
            samples = activeSamples,
            isScanning = sensorState.isScanning,
            isValidationOk = sensorState.isValidationOk,
            validationCodeName = sensorState.validationCodeName,
            validationHint = sensorState.validationHint,
            rateBpm = activeRate,
            confidencePct = activeConfidence,
            metricStable = activeStable,
            elapsedSeconds = sensorState.elapsedScanSeconds,
            isDemoMode = sensorState.isDemoMode
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceCard),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Signal Monitor",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Presage SmartSpectra Contactless rPPG",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted)
                    )
                }
                if (sensorState.isDemoMode) {
                    DemoBadge()
                }
            }
        }

        // Camera Preview / Sensor Canvas Box
        item(key = "camera_preview") {
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CameraPreviewHeight),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = Color.Black),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!sensorState.isDemoMode) {
                        AndroidView(
                            factory = { previewView },
                            onReset = {},
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (!sensorState.isScanning || sensorState.isDemoMode) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(if (sensorState.isDemoMode) Color(0xCC000000) else Color(0x88000000))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = if (sensorState.isDemoMode) Icons.Default.Science else Icons.Default.Videocam,
                                contentDescription = null,
                                tint = if (sensorState.isDemoMode) DemoOrange else SkyBluePrimary,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (sensorState.isDemoMode) "Demo Sensing Active" else "Camera Sensor Ready",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = sensorState.processingStatus,
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                        }
                    }

                    // Face & Light Framing Guide during live camera scan
                    if (sensorState.isScanning && !sensorState.isDemoMode) {
                        val guideColor = if (sensorState.isValidationOk) {
                            StatusSuccess.copy(alpha = 0.75f)
                        } else {
                            Color.White.copy(alpha = 0.55f)
                        }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val ovalW = size.width * 0.42f
                            val ovalH = size.height * 0.54f
                            val topLeft = Offset(
                                x = (size.width - ovalW) / 2f,
                                y = size.height * 0.11f
                            )
                            drawOval(
                                color = guideColor,
                                topLeft = topLeft,
                                size = Size(ovalW, ovalH),
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                                )
                            )
                        }
                    }

                    // Status Pill Overlay
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x99000000))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (sensorState.isScanning) {
                                "SCANNING (${sensorState.scanTimeRemainingSeconds}s)"
                            } else if (sensorState.isScanComplete) {
                                "COMPLETE"
                            } else {
                                "STANDBY"
                            },
                            color = if (sensorState.isScanning) SkyBluePrimary else if (sensorState.isScanComplete) StatusSuccess else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // Live FPS & Adaptive Light Telemetry Pill
                    if (sensorState.isScanning && !sensorState.isDemoMode && (sensorState.measuredFps != null || sensorState.sceneLuminance != null)) {
                        val fpsText = sensorState.measuredFps?.let { "${it} FPS" } ?: "-- FPS"
                        val luma = sensorState.sceneLuminance
                        val lightText = when {
                            luma == null -> ""
                            luma < 85 -> " • Low Light"
                            luma > 205 -> " • Bright"
                            else -> " • Light OK"
                        }
                        val evText = if (sensorState.exposureCompensationEv != 0) {
                            val sign = if (sensorState.exposureCompensationEv > 0) "+" else ""
                            " ($sign${sensorState.exposureCompensationEv} EV)"
                        } else {
                            ""
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x99000000))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$fpsText$lightText$evText",
                                color = if ((sensorState.measuredFps ?: 0) >= 25) StatusSuccess else Color(0xFFFDE68A),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Live Validation Hint Overlay when scanning & non-OK
                    if (sensorState.isScanning && !sensorState.isDemoMode && !sensorState.isValidationOk && sensorState.validationHint.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0xCC7C2D12))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = sensorState.validationHint,
                                color = Color(0xFFFEF3C7),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Error / Connection Alert Banner
        if (sensorState.sensorError != null && !sensorState.isScanning) {
            item(key = "sensor_error") {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.outlinedCardColors(containerColor = StatusDanger.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = StatusDanger,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Sensor Connection Notice",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = StatusDanger
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = sensorState.processingStatus,
                            fontSize = 11.sp,
                            color = TextSlateDark
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onStartScan(previewView) },
                                colors = ButtonDefaults.buttonColors(containerColor = StatusDanger),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Retry Scan", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = onLoadDemoVitals,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Switch to Demo Mode", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Empty Scan Diagnostic Banner (when a scan finished with no metrics recorded)
        if (!sensorState.isScanning &&
            !sensorState.isScanComplete &&
            sensorState.hasAttemptedScan &&
            !sensorState.isDemoMode &&
            sensorState.sensorError == null
        ) {
            item(key = "no_measurement_recorded") {
                val diagnosticHints = buildList {
                    if (sensorState.sawLowFrameRateDuringScan || (sensorState.measuredFps != null && sensorState.measuredFps < 25)) {
                        add("• Camera frame rate was too low (${sensorState.measuredFps ?: "<25"} FPS) — face a bright steady light source so exposure stays fast.")
                    }
                    if (sensorState.sawFaceTrackingIssueDuringScan) {
                        add("• Face was not consistently detected — center your face inside the dashed oval guide with eyes & forehead uncovered.")
                    }
                    if (sensorState.sceneLuminance != null && sensorState.sceneLuminance < 95) {
                        add("• Face region appeared dim (luma ${sensorState.sceneLuminance}/255) — avoid bright windows behind you.")
                    }
                    if (isEmpty()) {
                        add("• No stable optical signal locked — keep your face centered in the oval guide and hold still for the full scan.")
                    }
                }
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.outlinedCardColors(containerColor = StatusWarning.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = StatusWarning,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "No Measurement Recorded",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = StatusWarning
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = diagnosticHints.joinToString("\n"),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = TextSlateDark
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onStartScan(previewView) },
                                colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Retry Scan", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = onLoadDemoVitals,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Try Demo Mode", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // 30-Second Progress Indicator during active scan
        if (sensorState.isScanning) {
            item(key = "scan_progress") {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.outlinedCardColors(containerColor = SkyBlueLight.copy(alpha = 0.25f)),
                    border = BorderStroke(1.dp, SkyBluePrimary.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = SkyBluePrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${sensorState.scanDurationSeconds}-Second Measurement Window",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = SkyBluePrimary
                                )
                            }
                            Text(
                                text = "${sensorState.scanTimeRemainingSeconds}s remaining",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = SkyBlueDark
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { sensorState.scanProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = SkyBluePrimary,
                            trackColor = SkyBlueLight
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Auto-completes at ${sensorState.scanDurationSeconds}s • Tap 'Stop & Get Result' anytime",
                            fontSize = 10.sp,
                            color = TextSlateMuted
                        )
                    }
                }
            }
        }

        // Measurement Completed Banner
        if (sensorState.isScanComplete) {
            item(key = "scan_complete") {
                val missingPulse = !sensorState.isDemoMode && sensorState.latestReading?.pulseBpm == null
                val missingHrv = !sensorState.isDemoMode && sensorState.latestReading?.hrvRmssdMs == null
                val hasPartialCardioMissing = missingPulse || missingHrv

                val bannerColor = if (hasPartialCardioMissing) StatusWarning else StatusSuccess
                val bannerTitle = when {
                    missingPulse && missingHrv -> "Partial Capture — Pulse & HRV Unavailable"
                    missingPulse -> "Partial Capture — Pulse Rate Unavailable"
                    missingHrv -> "Partial Capture — HRV Unavailable"
                    else -> "Measurement Captured!"
                }
                val bannerBody = if (!hasPartialCardioMissing) {
                    "Consolidated vitals ready. Tap any card below for AI Explain & Act."
                } else {
                    val reasons = buildList {
                        val lowFps = sensorState.sawLowFrameRateDuringScan ||
                            sensorState.validationCodeName == "FRAME_RATE_TOO_LOW"
                        val faceIssue = sensorState.sawFaceTrackingIssueDuringScan ||
                            sensorState.validationCodeName in setOf(
                                "NO_FACE_FOUND",
                                "FACE_NOT_CENTERED",
                                "FACE_NOT_FORWARD",
                                "FACE_SIZE_OUT_OF_RANGE",
                                "FACE_TOO_FAR",
                                "FACE_TOO_CLOSE",
                                "FACE_TOO_HIGH",
                                "FACE_TOO_LOW"
                            )
                        if (lowFps) {
                            add("• Camera frame rate dropped below 25 FPS (FRAME_RATE_TOO_LOW) — scan in brighter, even front lighting so auto-exposure stays fast.")
                        }
                        if (faceIssue) {
                            add("• Face lock was lost or out of range — keep your face clearly visible and centered in the upper frame while keeping shoulders/chest in view.")
                        }
                        if (!lowFps && !faceIssue) {
                            add("• Optical cardio signal did not lock — face a light source directly, keep your face well-lit in the upper frame, and hold still for the full scan.")
                        }
                        if (missingHrv && !missingPulse && sensorState.scanDurationSeconds < 60) {
                            add("• Optical HRV requires a continuous pulse trace; try holding still or switching to 60s (Full SDK HRV).")
                        }
                    }
                    reasons.joinToString("\n")
                }

                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.outlinedCardColors(containerColor = bannerColor.copy(alpha = 0.1f)),
                    border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = if (hasPartialCardioMissing) Icons.Default.Warning else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = bannerColor,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = bannerTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = bannerColor
                            )
                            Text(
                                text = bannerBody,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = TextSlateMuted
                            )
                        }
                    }
                }
            }
        }

        // Authentic Live SmartSpectra Waveform Signal Graph (Pulse Wave + Breathing Trace)
        item(key = "live_signal_graph") {
            LiveSignalGraph(
                samples = activeSamples,
                selectedTraceType = selectedTraceType,
                onSelectTraceType = { chosen ->
                    userLockedTraceTab = true
                    selectedTraceType = chosen
                },
                diagnostic = traceDiagnostic,
                isScanning = sensorState.isScanning,
                rateBpm = activeRate,
                confidencePct = activeConfidence,
                isValidationOk = sensorState.isValidationOk,
                validationCodeName = sensorState.validationCodeName,
                isDemoMode = sensorState.isDemoMode,
                hasAlternateBreathingSamples = selectedTraceType == WaveformTraceType.PULSE && breathingSamples.isNotEmpty()
            )
        }

        // Measurement Control Buttons & Duration Selector (30s Standard w/ Optical HRV vs 60s Full Native HRV)
        item(key = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Scan Window:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSlateMuted
                    )
                    FilterChip(
                        selected = sensorState.scanDurationSeconds == 30,
                        onClick = { onSelectScanDuration(30) },
                        enabled = !sensorState.isScanning,
                        label = { Text("30s (+ Optical HRV)", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = sensorState.scanDurationSeconds >= 60,
                        onClick = { onSelectScanDuration(60) },
                        enabled = !sensorState.isScanning,
                        label = { Text("60s (Full SDK HRV)", fontSize = 11.sp) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (sensorState.isScanning) {
                        Button(
                            onClick = onStopScan,
                            colors = ButtonDefaults.buttonColors(containerColor = StatusDanger),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop & Get Result", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = {
                                userLockedTraceTab = false
                                onStartScan(previewView)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                if (sensorState.isScanComplete) "Start New ${sensorState.scanDurationSeconds}s Scan"
                                else "Start ${sensorState.scanDurationSeconds}s Scan"
                            )
                        }
                    }

                    if (sensorState.isDemoMode) {
                        OutlinedButton(
                            onClick = onClearDemoData,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Clear Demo")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                userLockedTraceTab = false
                                onLoadDemoVitals()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Demo Mode")
                        }
                    }
                }
            }
        }

        // Measured Metrics Cards (each using its real individual confidence & stability flag)
        item(key = "metrics_row_1") {
            val latest = sensorState.latestReading
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val pulseVal = latest?.pulseBpm?.toString() ?: "--"
                val pulseConf = latest?.pulseConfidencePct ?: latest?.confidencePct
                val pulseInRange = latest?.pulseBpm?.let { it in 40..180 } ?: true
                val pulseAttention = latest?.pulseBpm != null &&
                    (latest.pulseStable == false || !pulseInRange || (pulseConf ?: 100) < 50)
                val pulseStatus = when {
                    latest?.pulseBpm == null -> "No reading yet"
                    !pulseInRange -> "Outside 40–180 bpm range"
                    latest.pulseStable == false -> "Unstable — reduce motion"
                    (pulseConf ?: 0) < 50 -> "Window warming up"
                    else -> "Steady optical cadence"
                }
                MetricCard(
                    title = "Pulse Rate",
                    value = pulseVal,
                    unit = "bpm",
                    icon = Icons.Default.Favorite,
                    statusText = pulseStatus,
                    isAttention = pulseAttention,
                    confidencePct = pulseConf,
                    onExplainAndAct = { onExplainMetric("Pulse Rate", pulseVal, "bpm", pulseConf) },
                    modifier = Modifier.weight(1f)
                )

                val hrvVal = latest?.hrvRmssdMs?.toString() ?: "--"
                val hrvConf = latest?.hrvConfidencePct
                val hrvAttention = latest?.hrvRmssdMs != null &&
                    (latest.hrvStable == false || (hrvConf ?: 0) < 35)
                val hrvStatus = when {
                    latest?.hrvRmssdMs == null && sensorState.isScanning -> "Collecting beat intervals..."
                    latest?.hrvRmssdMs == null -> "Requires steady pulse"
                    latest.hrvStable == false -> "Unstable NN intervals"
                    (hrvConf ?: 0) == 0 && !sensorState.isDemoMode -> "Full conf. needs 60s window"
                    latest.isHrvFromWaveformIbi && (hrvConf ?: 0) < 50 -> "Optical IBI warming up"
                    latest.isHrvFromWaveformIbi -> "Optical beat-to-beat IBI"
                    else -> "Beat-to-beat variability"
                }
                MetricCard(
                    title = "HRV (RMSSD)",
                    value = hrvVal,
                    unit = "ms",
                    icon = Icons.Default.Timeline,
                    statusText = hrvStatus,
                    isAttention = hrvAttention,
                    confidencePct = hrvConf,
                    onExplainAndAct = { onExplainMetric("Heart Rate Variability (RMSSD)", hrvVal, "ms", hrvConf) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "metrics_row_2") {
            val latest = sensorState.latestReading
            val brVal = latest?.breathingRateBpm?.toString() ?: "--"
            val brConf = latest?.breathingConfidencePct ?: latest?.confidencePct
            val brInRange = latest?.breathingRateBpm?.let { it in 4..40 } ?: true
            val brAttention = latest?.breathingRateBpm != null &&
                (latest.breathingStable == false || !brInRange || (brConf ?: 100) < 50)
            val brStatus = when {
                latest?.breathingRateBpm == null -> "No reading yet"
                !brInRange -> "Outside 4–40 br/min range"
                latest.breathingStable == false -> "Unstable — prop phone still"
                (brConf ?: 0) < 50 -> "Window warming up"
                else -> "Steady respiratory cycle"
            }
            MetricCard(
                title = "Breathing Rate",
                value = brVal,
                unit = "br/min",
                icon = Icons.Default.Air,
                statusText = brStatus,
                isAttention = brAttention,
                confidencePct = brConf,
                onExplainAndAct = { onExplainMetric("Breathing Rate", brVal, "br/min", brConf) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Operating Conditions & Presage Model Cards Reference
        item(key = "model_cards") {
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showModelCardDetails = !showModelCardDetails },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = SkyBluePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Model Cards & Signal Conditions",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = TextSlateDark
                            )
                        }
                        Icon(
                            imageVector = if (showModelCardDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = TextSlateMuted
                        )
                    }

                    if (showModelCardDetails) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "• Pulse Rate (40–180 bpm; resting 40–110): Works when face/upper chest is unobstructed, well-lit without flicker, and still.\n" +
                                "• Breathing Rate & Trace (4–40 br/min): Requires stable mount (handheld motion corrupts chest trace) and clear upper torso (avoid all-dark or tight stripes).\n" +
                                "• HRV (40–110 bpm pulse): Estimates live beat-to-beat RMSSD from the systolic pulse trace within ~10–30s; 60s scans also capture Presage's native 60s HRV stats.\n" +
                                "• Noisy Traces: Irregular/jagged peaks, low confidence, `stable: false`, or non-OK ValidationStatus indicate motion, lighting, or occlusion — resolve the cause first.",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted),
                            lineHeight = 16.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = { uriHandler.openUri(SignalQualityAssessor.MODEL_CARDS_URL) },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text(
                                text = "Open Presage Model Cards & Limitations ↗",
                                color = SkyBluePrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
