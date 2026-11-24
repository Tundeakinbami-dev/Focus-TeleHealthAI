package com.focustelehealth.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Shield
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
import com.focustelehealth.app.ai.model.SupportedLanguage
import com.focustelehealth.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopAppBarWithLanguage(
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    currentInferenceMode: InferenceModeManager.AppInferenceMode,
    strictOfflineLockEnabled: Boolean,
    onOpenPrivacy: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = BackgroundWhite,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // App Wordmark
            Column {
                Text(
                    text = "FOCUS TELEHEALTH",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        color = SkyBluePrimary
                    )
                )
                Text(
                    text = "Hybrid AI Intelligence",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextSlateMuted)
                )
            }

            // Right Actions: Inference Mode Badge & Language Selector
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Inference Mode / Privacy Indicator Pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (strictOfflineLockEnabled) SkyBlueLight else SurfaceCard)
                        .clickable { onOpenPrivacy() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "Privacy Shield",
                            tint = if (strictOfflineLockEnabled) SkyBluePrimary else TextSlateMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (strictOfflineLockEnabled) "Strict Local" else "Hybrid AI",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (strictOfflineLockEnabled) SkyBluePrimary else TextSlateDark
                        )
                    }
                }

                // Multilingual Selector Dropdown
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceCard)
                            .clickable { expanded = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Select Language",
                            tint = SkyBluePrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = selectedLanguage.code.uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSlateDark
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = TextSlateMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        SupportedLanguage.entries.forEach { lang ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = "${lang.englishName} (${lang.nativeName})",
                                            fontWeight = if (lang == selectedLanguage) FontWeight.Bold else FontWeight.Normal
                                        )
                                        Text(
                                            text = if (lang.isEligibleForOnDevice) "On-Device Validated" else "Cloud Gemini",
                                            fontSize = 10.sp,
                                            color = if (lang.isEligibleForOnDevice) StatusSuccess else SkyBluePrimary
                                        )
                                    }
                                },
                                onClick = {
                                    onLanguageSelected(lang)
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
