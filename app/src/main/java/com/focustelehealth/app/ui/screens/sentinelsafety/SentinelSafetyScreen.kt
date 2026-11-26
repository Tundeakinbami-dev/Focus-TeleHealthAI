package com.focustelehealth.app.ui.screens.sentinelsafety

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focustelehealth.app.domain.SafetyAssessment
import com.focustelehealth.app.sensing.VitalsReading
import com.focustelehealth.app.ui.theme.*

@Composable
fun SentinelSafetyScreen(
    latestReading: VitalsReading?
) {
    var hasChestPain by remember { mutableStateOf(false) }
    var hasBreathingDiff by remember { mutableStateOf(false) }
    var hasDizziness by remember { mutableStateOf(false) }
    var hasWeakness by remember { mutableStateOf(false) }

    val symptomAssessment = remember(hasChestPain, hasBreathingDiff, hasDizziness, hasWeakness) {
        SafetyAssessment.evaluateSymptoms(
            hasChestPain = hasChestPain,
            hasSevereBreathingDifficulty = hasBreathingDiff,
            hasDizzinessOrFainting = hasDizziness,
            hasSuddenWeaknessOrNumbness = hasWeakness
        )
    }

    val vitalsAssessment = remember(latestReading) {
        SafetyAssessment.evaluateVitalsInformational(
            pulseBpm = latestReading?.pulseBpm,
            breathingRateBpm = latestReading?.breathingRateBpm,
            spo2Pct = latestReading?.manualSpo2Pct
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceCard),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "header") {
            Column {
                Text(
                    text = "Sentinel Safety",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Informational awareness and safety thresholds.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted)
                )
            }
        }

        // Prominent Emergency Alert Card if red-flags triggered
        if (symptomAssessment.requiresImmediateEmergencyCare) {
            item(key = "emergency_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2)),
                    border = BorderStroke(2.dp, StatusDanger)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = StatusDanger,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = symptomAssessment.indicatorBadge,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = StatusDanger
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = symptomAssessment.explanation,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = Color(0xFF991B1B),
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = symptomAssessment.recommendedAction,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = Color(0xFF7F1D1D),
                                fontWeight = FontWeight.ExtraBold
                            )
                        )
                    }
                }
            }
        }

        // Voluntary Symptom Check-in Card
        item(key = "symptom_checkin") {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Voluntary Symptom Check-In",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Indicate any urgent symptoms you are currently feeling.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = hasChestPain, onCheckedChange = { hasChestPain = it })
                        Text("Chest pain, pressure, or tightness", style = MaterialTheme.typography.bodyMedium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = hasBreathingDiff, onCheckedChange = { hasBreathingDiff = it })
                        Text("Severe difficulty breathing or shortness of breath", style = MaterialTheme.typography.bodyMedium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = hasDizziness, onCheckedChange = { hasDizziness = it })
                        Text("Sudden dizziness, faintness, or lightheadedness", style = MaterialTheme.typography.bodyMedium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = hasWeakness, onCheckedChange = { hasWeakness = it })
                        Text("Sudden facial droop, arm weakness, or numbness", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // Vitals Safety Assessment Card
        item(key = "vitals_status") {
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
                            text = "Physiological Indicator Status",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = vitalsAssessment.indicatorBadge,
                            color = if (vitalsAssessment.urgencyLevel == SafetyAssessment.UrgencyLevel.WARRANTS_ATTENTION) StatusWarning else StatusSuccess,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = vitalsAssessment.explanation,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Guidance: " + vitalsAssessment.recommendedAction,
                        style = MaterialTheme.typography.bodyMedium.copy(color = SkyBluePrimary, fontWeight = FontWeight.Medium)
                    )
                }
            }
        }

        // Configurable Informational Thresholds Explainer
        item(key = "thresholds") {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Informational Reference Thresholds",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "These reference ranges are informational guides, not diagnostic boundaries.",
                        style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Pulse Reference Range", fontSize = 13.sp)
                        Text("50 - 100 bpm", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextSlateDark)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = SurfaceBorder)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Breathing Rate Reference", fontSize = 13.sp)
                        Text("10 - 24 br/min", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextSlateDark)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = SurfaceBorder)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Manual SpO₂ Reference", fontSize = 13.sp)
                        Text("≥ 95%", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextSlateDark)
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
