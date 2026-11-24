package com.focustelehealth.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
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
import com.focustelehealth.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExplainAndActBottomSheet(
    metricTitle: String,
    metricValue: String,
    metricUnit: String,
    confidencePct: Int?,
    interpretationResult: InterpretationResult?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onAskCustomQuestion: (String) -> Unit
) {
    var customQuestion by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BackgroundWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Header: Title & Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Explain & Act",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "$metricTitle: $metricValue $metricUnit",
                        style = MaterialTheme.typography.bodyMedium.copy(color = SkyBluePrimary, fontWeight = FontWeight.SemiBold)
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = SkyBluePrimary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Consulting Hybrid AI...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else if (interpretationResult != null) {
                // Verified Inference Source Banner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = interpretationResult.statusBadge,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = SkyBluePrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    val sourceType = if (interpretationResult.inferenceSource.contains("On-Device", ignoreCase = true)) {
                        InferenceSourceType.ON_DEVICE
                    } else {
                        InferenceSourceType.IN_CLOUD
                    }
                    InferenceSourceBadge(source = sourceType)
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Plain Meaning
                Text(
                    text = "What This Observation Represents",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = TextSlateDark)
                )
                Text(
                    text = interpretationResult.plainMeaning,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Safe Next Steps
                Text(
                    text = "Recommended Safe Next Steps",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = TextSlateDark)
                )
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    interpretationResult.necessaryActions.forEach { action ->
                        Row(modifier = Modifier.padding(vertical = 3.dp)) {
                            Text(text = "• ", fontWeight = FontWeight.Bold, color = SkyBluePrimary)
                            Text(text = action, style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateDark))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Seek Care Red-Flag Guidance
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFEF2F2))
                        .border(1.dp, Color(0xFFFECACA), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = StatusDanger,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Emergency & Clinical Safety",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = StatusDanger
                            )
                            Text(
                                text = interpretationResult.seekCareWarning,
                                style = MaterialTheme.typography.bodyMedium.copy(color = Color(0xFF991B1B)),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Limitations Disclaimer
                Text(
                    text = interpretationResult.measurementLimitations,
                    style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Custom Question Input Bar
            Text(
                text = "Ask a Follow-Up Question",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = TextSlateDark)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = customQuestion,
                    onValueChange = { customQuestion = it },
                    placeholder = { Text("e.g. Why might this reading fluctuate?", fontSize = 13.sp) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (customQuestion.isNotBlank()) {
                            onAskCustomQuestion(customQuestion)
                            customQuestion = ""
                        }
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(SkyBluePrimary)
                ) {
                    Icon(
                        imageVector = Icons.Default.Send,
                        contentDescription = "Send Question",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
