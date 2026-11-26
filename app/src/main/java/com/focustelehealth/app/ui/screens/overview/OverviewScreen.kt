package com.focustelehealth.app.ui.screens.overview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focustelehealth.app.ai.InferenceModeManager
import com.focustelehealth.app.ai.model.InferenceSourceType
import com.focustelehealth.app.ai.model.InterpretationResult
import com.focustelehealth.app.data.local.MeasurementEntity
import com.focustelehealth.app.sensing.VitalsReading
import com.focustelehealth.app.ui.components.DemoBadge
import com.focustelehealth.app.ui.components.InferenceSourceBadge
import com.focustelehealth.app.ui.components.MetricCard
import com.focustelehealth.app.ui.navigation.NavDestination
import com.focustelehealth.app.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun OverviewScreen(
    latestReading: VitalsReading?,
    latestInterpretation: InterpretationResult?,
    inferenceMode: InferenceModeManager.AppInferenceMode,
    historyList: List<MeasurementEntity>,
    onNavigate: (NavDestination) -> Unit,
    onExplainMetric: (String, String, String, Int?) -> Unit,
    onRequest7DaySummary: () -> Unit
) {
    var showCloudConsentDialog by remember { mutableStateOf(false) }
    val todayDate = remember {
        SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(Date())
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceCard),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Welcome Header
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Welcome back",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted)
                    )
                    Text(
                        text = "Wellbeing Overview",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = todayDate,
                        style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted)
                    )
                }
                if (latestReading?.isDemoData == true) {
                    DemoBadge()
                }
            }
        }

        // Quick Navigation Shortcuts
        item(key = "shortcuts") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onNavigate(NavDestination.SignalMonitor) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Scan Vitals", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = { onNavigate(NavDestination.FocusSense) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    Icon(Icons.Default.SelfImprovement, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Focus Sense", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = { onNavigate(NavDestination.SentinelSafety) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Safety", fontSize = 12.sp)
                }
            }
        }

        // Latest Physiological Metrics Section
        item(key = "metrics_section") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Latest Observations",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val pulseVal = latestReading?.pulseBpm?.toString() ?: "--"
                    MetricCard(
                        title = "Pulse",
                        value = pulseVal,
                        unit = "bpm",
                        icon = Icons.Default.Favorite,
                        statusText = if (latestReading?.pulseBpm != null) "Resting baseline" else "No recent scan",
                        confidencePct = latestReading?.confidencePct,
                        onExplainAndAct = { onExplainMetric("Pulse Rate", pulseVal, "bpm", latestReading?.confidencePct) },
                        modifier = Modifier.weight(1f)
                    )

                    val hrvVal = latestReading?.hrvRmssdMs?.toString() ?: "--"
                    val hrvConf = latestReading?.hrvConfidencePct ?: latestReading?.confidencePct
                    MetricCard(
                        title = "HRV (RMSSD)",
                        value = hrvVal,
                        unit = "ms",
                        icon = Icons.Default.Timeline,
                        statusText = when {
                            latestReading?.hrvRmssdMs == null -> "No recent scan"
                            latestReading.isHrvFromWaveformIbi -> "Optical beat-to-beat IBI"
                            else -> "Autonomic variability"
                        },
                        confidencePct = hrvConf,
                        onExplainAndAct = { onExplainMetric("Heart Rate Variability", hrvVal, "ms", hrvConf) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val brVal = latestReading?.breathingRateBpm?.toString() ?: "--"
                    MetricCard(
                        title = "Breathing",
                        value = brVal,
                        unit = "br/min",
                        icon = Icons.Default.Air,
                        statusText = if (latestReading?.breathingRateBpm != null) "Respiratory cadence" else "No recent scan",
                        confidencePct = latestReading?.confidencePct,
                        onExplainAndAct = { onExplainMetric("Breathing Rate", brVal, "br/min", latestReading?.confidencePct) },
                        modifier = Modifier.weight(1f)
                    )

                    val spo2Val = latestReading?.manualSpo2Pct?.toString() ?: "--"
                    MetricCard(
                        title = "SpO₂ (Manual)",
                        value = spo2Val,
                        unit = "%",
                        icon = Icons.Default.Speed,
                        statusText = if (latestReading?.manualSpo2Pct != null) "User entered" else "External entry",
                        onExplainAndAct = { onExplainMetric("Blood Oxygen (SpO₂)", spo2Val, "%", null) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Latest AI Wellbeing Interpretation Card
        item(key = "ai_card") {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Wellbeing Intelligence",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        if (latestInterpretation != null) {
                            InferenceSourceBadge(result = latestInterpretation)
                        } else {
                            val fallbackSource = if (inferenceMode == InferenceModeManager.AppInferenceMode.ONLY_IN_CLOUD) {
                                InferenceSourceType.IN_CLOUD
                            } else {
                                InferenceSourceType.ON_DEVICE
                            }
                            InferenceSourceBadge(source = fallbackSource)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (latestInterpretation != null) {
                        val isErr = !latestInterpretation.isSuccess
                        Text(
                            text = if (isErr) {
                                latestInterpretation.errorMessage ?: latestInterpretation.plainMeaning
                            } else {
                                latestInterpretation.plainMeaning
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = if (isErr) StatusDanger else TextSlateDark
                            )
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = (if (isErr) "Next steps: " else "Actions: ") +
                                latestInterpretation.necessaryActions.joinToString(", "),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = if (isErr) TextSlateMuted else SkyBluePrimary,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    } else {
                        Text(
                            text = "Take a quick scan in Signal Monitor to receive a real-time, non-diagnostic AI wellbeing explanation.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted)
                        )
                    }
                }
            }
        }

        // 7-Day Longitudinal Trends Section
        item(key = "trends_card") {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "7-Day Wellbeing Trends",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (historyList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = TextSlateMuted,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No historical measurements recorded yet.",
                                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted)
                                )
                                Text(
                                    text = "Measurement history is opt-in for privacy.",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "${historyList.size} observation(s) recorded in the last 7 days.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateDark)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Generate 7-Day Wellness Summary (Cloud Inference with explicit consent)
                    Button(
                        onClick = { showCloudConsentDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Generate 7-Day Wellness Summary", fontSize = 13.sp)
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    // Cloud Transmission Consent Dialog
    if (showCloudConsentDialog) {
        AlertDialog(
            onDismissRequest = { showCloudConsentDialog = false },
            title = {
                Text(
                    text = "Cloud Processing Confirmation",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "Generating a longitudinal 7-day summary requires synthesizing multiple days of observations. This request will be processed via a Cloud-hosted Gemini model.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "• Raw camera frames or biometric streams are NEVER uploaded.\n• Only minimal statistical summary points are transmitted.\n• The generated summary is informational, not a medical report.",
                        style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCloudConsentDialog = false
                        onRequest7DaySummary()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary)
                ) {
                    Text("I Agree & Generate")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCloudConsentDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
