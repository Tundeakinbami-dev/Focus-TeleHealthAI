package com.focustelehealth.app.ui.screens.focussense

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focustelehealth.app.ai.model.InferenceSourceType
import com.focustelehealth.app.ai.model.InterpretationResult
import com.focustelehealth.app.domain.FocusResetRecommendation
import com.focustelehealth.app.sensing.VitalsReading
import com.focustelehealth.app.ui.components.InferenceSourceBadge
import com.focustelehealth.app.ui.theme.*

@Composable
fun FocusSenseScreen(
    latestReading: VitalsReading?,
    interpretationResult: InterpretationResult?,
    isLoadingAi: Boolean,
    onAnalyzeFocusCheckIn: (focusScore: Int, sleep: String, energy: String, stress: String, note: String?) -> Unit
) {
    var focusScore by remember { mutableFloatStateOf(7f) }
    var sleepQuality by remember { mutableStateOf("Good") }
    var energyLevel by remember { mutableStateOf("Moderate") }
    var stressLevel by remember { mutableStateOf("Calm") }
    var userObservation by remember { mutableStateOf("") }

    val sleepOptions = listOf("Poor", "Fair", "Good", "Restful")
    val energyOptions = listOf("Low", "Moderate", "High", "Peak")
    val stressOptions = listOf("Calm", "Mild", "Moderate", "Tense")

    val recommendations = remember(stressLevel, energyLevel) {
        FocusResetRecommendation.getRecommendationsForState(stressLevel, energyLevel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceCard)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Title & Guardrail Context
        Text(
            text = "Focus Sense",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
        )
        Text(
            text = "Personal focus context and gentle restorative routines.",
            style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted)
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Check-in Form Card
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
            border = BorderStroke(1.dp, SurfaceBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Daily Focus Check-In",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Focus Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Current Focus Rating", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(text = "${focusScore.toInt()} / 10", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SkyBluePrimary)
                }
                Slider(
                    value = focusScore,
                    onValueChange = { focusScore = it },
                    valueRange = 1f..10f,
                    steps = 8,
                    colors = SliderDefaults.colors(thumbColor = SkyBluePrimary, activeTrackColor = SkyBluePrimary)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Sleep Quality
                Text(text = "Last Night's Sleep", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sleepOptions.forEach { opt ->
                        val selected = sleepQuality == opt
                        FilterChip(
                            selected = selected,
                            onClick = { sleepQuality = opt },
                            label = { Text(opt, fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Energy Level
                Text(text = "Energy Level", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    energyOptions.forEach { opt ->
                        val selected = energyLevel == opt
                        FilterChip(
                            selected = selected,
                            onClick = { energyLevel = opt },
                            label = { Text(opt, fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Stress/Tension
                Text(text = "Perceived Stress / Tension", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stressOptions.forEach { opt ->
                        val selected = stressLevel == opt
                        FilterChip(
                            selected = selected,
                            onClick = { stressLevel = opt },
                            label = { Text(opt, fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Notes
                OutlinedTextField(
                    value = userObservation,
                    onValueChange = { userObservation = it },
                    label = { Text("Personal observation (optional)", fontSize = 12.sp) },
                    placeholder = { Text("e.g. Worked at laptop for 3 hours straight", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Analyze Action (PREFER_ON_DEVICE)
                Button(
                    onClick = {
                        onAnalyzeFocusCheckIn(
                            focusScore.toInt(),
                            sleepQuality,
                            energyLevel,
                            stressLevel,
                            userObservation.ifBlank { null }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = SkyBluePrimary),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isLoadingAi
                ) {
                    if (isLoadingAi) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analyzing Context...")
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analyze Focus Context")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // AI Interpretation Result Card
        if (interpretationResult != null) {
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
                            text = interpretationResult.statusBadge,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = SkyBluePrimary)
                        )
                        val source = if (interpretationResult.inferenceSource.contains("On-Device", ignoreCase = true)) {
                            InferenceSourceType.ON_DEVICE
                        } else {
                            InferenceSourceType.IN_CLOUD
                        }
                        InferenceSourceBadge(source = source)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = interpretationResult.plainMeaning,
                        style = MaterialTheme.typography.bodyLarge
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Suggested Actions:",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = TextSlateDark
                    )
                    interpretationResult.necessaryActions.forEach { act ->
                        Text(
                            text = "• $act",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateDark),
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Restorative Focus Reset Routines
        Text(
            text = "Safe Focus-Reset Actions",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        )
        Spacer(modifier = Modifier.height(8.dp))

        recommendations.forEach { rec ->
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = SkyBluePrimary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = rec.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(text = "${rec.durationMinutes} min", fontSize = 11.sp, color = TextSlateMuted)
                        }
                        Text(
                            text = rec.description,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
