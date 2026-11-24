package com.focustelehealth.app.ui.screens.signalmonitor

import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.focustelehealth.app.sensing.SensorState
import com.focustelehealth.app.ui.components.DemoBadge
import com.focustelehealth.app.ui.components.ExplainAndActBottomSheet
import com.focustelehealth.app.ui.components.MetricCard
import com.focustelehealth.app.ui.theme.*

@Composable
fun SignalMonitorScreen(
    sensorState: SensorState,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onLoadDemoVitals: () -> Unit,
    onClearDemoData: () -> Unit,
    onManualSpo2Change: (Int?) -> Unit,
    onExplainMetric: (title: String, value: String, unit: String, confidence: Int?) -> Unit
) {
    var manualSpo2Input by remember { mutableStateOf(sensorState.latestReading?.manualSpo2Pct?.toString() ?: "") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceCard)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Header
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

        Spacer(modifier = Modifier.height(16.dp))

        // Camera Preview / Sensor Canvas Box
        OutlinedCard(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.outlinedCardColors(containerColor = Color.Black),
            border = BorderStroke(1.dp, SurfaceBorder)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (sensorState.isScanning && !sensorState.isDemoMode) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (sensorState.isDemoMode) Icons.Default.Science else Icons.Default.Videocam,
                            contentDescription = null,
                            tint = if (sensorState.isDemoMode) DemoOrange else SkyBluePrimary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (sensorState.isDemoMode) "Demo Sensing Active" else "Camera Preview Ready",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = sensorState.processingStatus,
                            color = Color.LightGray,
                            fontSize = 12.sp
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
                        text = if (sensorState.isScanning) "SCANNING" else "STANDBY",
                        color = if (sensorState.isScanning) StatusSuccess else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Measurement Control Buttons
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
                    Text("Stop Scan")
                }
            } else {
                Button(
                    onClick = onStartScan,
                    colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Start Scan")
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
                Button(
                    onClick = onLoadDemoVitals,
                    colors = ButtonDefaults.buttonColors(containerColor = DemoOrange),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Load Demo Vitals", fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Live Physiological Metric Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val pulseVal = sensorState.latestReading?.pulseBpm?.toString() ?: "--"
            MetricCard(
                title = "Pulse Rate",
                value = pulseVal,
                unit = "bpm",
                icon = Icons.Default.Favorite,
                statusText = if (sensorState.latestReading?.pulseBpm != null) "Normal range observation" else "No reading",
                confidencePct = sensorState.latestReading?.confidencePct,
                onExplainAndAct = { onExplainMetric("Pulse Rate", pulseVal, "bpm", sensorState.latestReading?.confidencePct) },
                modifier = Modifier.weight(1f)
            )

            val hrvVal = sensorState.latestReading?.hrvRmssdMs?.toString() ?: "--"
            MetricCard(
                title = "HRV (RMSSD)",
                value = hrvVal,
                unit = "ms",
                icon = Icons.Default.Timeline,
                statusText = if (sensorState.latestReading?.hrvRmssdMs != null) "Normal variability" else "No reading",
                confidencePct = sensorState.latestReading?.confidencePct,
                onExplainAndAct = { onExplainMetric("Heart Rate Variability (RMSSD)", hrvVal, "ms", sensorState.latestReading?.confidencePct) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val brVal = sensorState.latestReading?.breathingRateBpm?.toString() ?: "--"
            MetricCard(
                title = "Breathing Rate",
                value = brVal,
                unit = "br/min",
                icon = Icons.Default.Air,
                statusText = if (sensorState.latestReading?.breathingRateBpm != null) "Relaxed respiratory rate" else "No reading",
                confidencePct = sensorState.latestReading?.confidencePct,
                onExplainAndAct = { onExplainMetric("Breathing Rate", brVal, "br/min", sensorState.latestReading?.confidencePct) },
                modifier = Modifier.weight(1f)
            )

            val spo2Val = sensorState.latestReading?.manualSpo2Pct?.toString() ?: "--"
            MetricCard(
                title = "SpO₂ (Manual)",
                value = spo2Val,
                unit = "%",
                icon = Icons.Default.Speed,
                statusText = if (sensorState.latestReading?.manualSpo2Pct != null) "Manual / External device" else "Not entered",
                onExplainAndAct = { onExplainMetric("Blood Oxygen (SpO₂)", spo2Val, "%", null) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Manual SpO2 Entry Box
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
            border = BorderStroke(1.dp, SurfaceBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Manual SpO₂ Entry",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "SmartSpectra camera sensing does not provide SpO₂. Enter readings from a fingertip pulse oximeter or certified wearable.",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted)
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = manualSpo2Input,
                        onValueChange = { input ->
                            manualSpo2Input = input
                            val num = input.toIntOrNull()
                            if (num in 50..100) {
                                onManualSpo2Change(num)
                            } else if (input.isBlank()) {
                                onManualSpo2Change(null)
                            }
                        },
                        placeholder = { Text("e.g. 98", fontSize = 13.sp) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("% SpO₂", fontWeight = FontWeight.Bold, color = TextSlateDark)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
