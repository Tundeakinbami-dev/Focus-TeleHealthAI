package com.focustelehealth.app.ui.screens.privacy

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focustelehealth.app.ai.InferenceModeManager
import com.focustelehealth.app.ai.model.InferenceAuditEvent
import com.focustelehealth.app.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun PrivacyCentreScreen(
    currentInferenceMode: InferenceModeManager.AppInferenceMode,
    strictOfflineLockEnabled: Boolean,
    onStrictOfflineLockChanged: (Boolean) -> Unit,
    onInferenceModeSelected: (InferenceModeManager.AppInferenceMode) -> Unit,
    onDeviceAiCount: Int,
    cloudAiCount: Int,
    failedAiCount: Int,
    auditEvents: List<InferenceAuditEvent>,
    historyEnabled: Boolean,
    onHistoryEnabledChanged: (Boolean) -> Unit,
    onClearLocalHistory: () -> Unit,
    firestoreSyncEnabled: Boolean,
    onFirestoreSyncEnabledChanged: (Boolean) -> Unit,
    onDeleteRemoteData: () -> Unit,
    appCheckConfigured: Boolean,
    firebaseConfigured: Boolean = appCheckConfigured,
    geminiKeyConfigured: Boolean = false,
    proxyConfigured: Boolean = false
) {
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showDeleteRemoteDialog by remember { mutableStateOf(false) }
    val recentEvents = remember(auditEvents) { auditEvents.take(5) }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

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
                    text = "Privacy Centre",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "AI transparency, inference routing, and complete data ownership.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted)
                )
            }
        }

        // Strict Offline On-Device Lock Card
        item(key = "offline_lock") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (strictOfflineLockEnabled) SkyBlueLight else BackgroundWhite
                ),
                border = BorderStroke(
                    1.dp,
                    if (strictOfflineLockEnabled) SkyBluePrimary else SurfaceBorder
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = if (strictOfflineLockEnabled) SkyBluePrimary else TextSlateDark,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Strict Offline On-Device Lock",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = TextSlateDark
                                )
                            }
                            Text(
                                text = "Guarantees zero cloud AI transmission. All inference runs locally on Gemini Nano.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        Switch(
                            checked = strictOfflineLockEnabled,
                            onCheckedChange = onStrictOfflineLockChanged,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = SkyBluePrimary,
                                checkedTrackColor = SkyBlueLight
                            )
                        )
                    }

                    if (strictOfflineLockEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "• Only on-device validated languages (English) are supported in this mode.\n• If local model or hardware is unavailable, requests fail with a clear message rather than falling back.",
                            style = MaterialTheme.typography.labelSmall.copy(color = SkyBlueDark)
                        )
                    }
                }
            }
        }

        // AI Inference Statistics Card
        item(key = "ai_audit") {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "AI Transparency Audit",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Real runtime counts returned by Firebase AI Logic SDK:",
                        style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Text(text = "$onDeviceAiCount", fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = StatusSuccess)
                            Text(text = "On-Device", fontSize = 12.sp, color = TextSlateMuted)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Text(text = "$cloudAiCount", fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = SkyBluePrimary)
                            Text(text = "Cloud (Gemini)", fontSize = 12.sp, color = TextSlateMuted)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Text(text = "$failedAiCount", fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = TextSlateMuted)
                            Text(text = "Failed / Blocked", fontSize = 12.sp, color = TextSlateMuted)
                        }
                    }
                }
            }
        }

        // Data Governance Controls Card
        item(key = "data_governance") {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Data Governance & Storage",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // History Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Local Measurement History", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Save vitals to on-device Room database (Off by default)", fontSize = 12.sp, color = TextSlateMuted)
                        }
                        Switch(checked = historyEnabled, onCheckedChange = onHistoryEnabledChanged)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Firestore Sync Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Cloud Firestore Sync", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Sync minimal non-diagnostic daily aggregates only", fontSize = 12.sp, color = TextSlateMuted)
                        }
                        Switch(checked = firestoreSyncEnabled, onCheckedChange = onFirestoreSyncEnabledChanged)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // App Check & AI Backend Status
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Secure AI Proxy", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            text = if (proxyConfigured) "Active (HTTPS)" else "Not configured",
                            color = if (proxyConfigured) StatusSuccess else TextSlateMuted,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Firebase AI Logic", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            text = if (firebaseConfigured) "Configured" else "Missing google-services.json",
                            color = if (firebaseConfigured) StatusSuccess else StatusWarning,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Direct Gemini API Key", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            text = if (geminiKeyConfigured) "Configured" else "Not configured",
                            color = if (geminiKeyConfigured) StatusSuccess else TextSlateMuted,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Firebase App Check", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            text = if (appCheckConfigured) "Active" else "Inactive",
                            color = if (appCheckConfigured) StatusSuccess else TextSlateMuted,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Deletion Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showClearHistoryDialog = true },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusDanger),
                            border = BorderStroke(1.dp, StatusDanger),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Clear Local History", fontSize = 11.sp)
                        }

                        OutlinedButton(
                            onClick = { showDeleteRemoteDialog = true },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusDanger),
                            border = BorderStroke(1.dp, StatusDanger),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Delete Remote Data", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Recent Audit Log Events
        item(key = "recent_events") {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = BackgroundWhite),
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Recent Inference Events",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (recentEvents.isEmpty()) {
                        Text(
                            text = "No AI inference requests recorded yet.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSlateMuted),
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        recentEvents.forEach { event ->
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${event.promptTopic} (${event.language.code.uppercase()})",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = timeFormatter.format(Date(event.timestamp)),
                                        fontSize = 11.sp,
                                        color = TextSlateMuted
                                    )
                                }
                                Text(
                                    text = "Source: ${event.actualSource.displayName} • ${event.durationMs}ms",
                                    fontSize = 11.sp,
                                    color = if (event.success) StatusSuccess else StatusDanger
                                )
                                Text(
                                    text = event.details,
                                    fontSize = 11.sp,
                                    color = TextSlateMuted
                                )
                                HorizontalDivider(modifier = Modifier.padding(top = 6.dp), color = SurfaceBorder)
                            }
                        }
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    // Clear Local History Dialog
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear Local Measurement History?") },
            text = { Text("All physiological readings stored locally on this device will be deleted permanently.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearHistoryDialog = false
                        onClearLocalHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusDanger)
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Delete Remote Data Dialog
    if (showDeleteRemoteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteRemoteDialog = false },
            title = { Text("Delete Remote Firestore Data?") },
            text = { Text("All daily summary aggregates synchronized under your account will be removed from Firestore.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteRemoteDialog = false
                        onDeleteRemoteData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusDanger)
                ) {
                    Text("Delete Remote")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteRemoteDialog = false }) { Text("Cancel") }
            }
        )
    }
}
