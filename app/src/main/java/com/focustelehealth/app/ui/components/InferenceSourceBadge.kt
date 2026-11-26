package com.focustelehealth.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focustelehealth.app.ai.model.InferenceSourceType
import com.focustelehealth.app.ai.model.InterpretationResult
import com.focustelehealth.app.ui.theme.SkyBlueDark
import com.focustelehealth.app.ui.theme.SkyBlueLight
import com.focustelehealth.app.ui.theme.StatusDanger

@Composable
fun InferenceSourceBadge(
    source: InferenceSourceType,
    modifier: Modifier = Modifier
) {
    val isOnDevice = source == InferenceSourceType.ON_DEVICE
    val bgColor = if (isOnDevice) Color(0xFFDCFCE7) else SkyBlueLight
    val textColor = if (isOnDevice) Color(0xFF166534) else SkyBlueDark
    val icon = if (isOnDevice) Icons.Default.Memory else Icons.Default.Cloud
    val label = when (source) {
        InferenceSourceType.ON_DEVICE -> "On-Device (Gemini Nano)"
        InferenceSourceType.IN_CLOUD -> "Cloud (Gemini)"
        InferenceSourceType.UNKNOWN -> "AI Runtime"
    }

    BadgePill(
        label = label,
        icon = icon,
        bgColor = bgColor,
        textColor = textColor,
        modifier = modifier
    )
}

/**
 * Renders the verified runtime origin for a completed [InterpretationResult],
 * or an honest error/blocked status pill when [InterpretationResult.isSuccess] is false.
 */
@Composable
fun InferenceSourceBadge(
    result: InterpretationResult,
    modifier: Modifier = Modifier
) {
    if (!result.isSuccess) {
        val isBlocked = result.inferenceSource == "BLOCKED_BY_STRICT_LOCK" ||
            result.inferenceSource == "ON_DEVICE_UNAVAILABLE"
        val label = when (result.inferenceSource) {
            "CONFIG_MISSING" -> "Setup Required"
            "BLOCKED_BY_STRICT_LOCK", "ON_DEVICE_UNAVAILABLE" -> "Strict Lock"
            else -> "AI Unavailable"
        }
        BadgePill(
            label = label,
            icon = if (isBlocked) Icons.Default.Lock else Icons.Default.ErrorOutline,
            bgColor = Color(0xFFFEE2E2),
            textColor = StatusDanger,
            modifier = modifier
        )
        return
    }

    val sourceType = when {
        result.inferenceSource.contains("On-Device", ignoreCase = true) -> InferenceSourceType.ON_DEVICE
        result.inferenceSource.contains("Cloud", ignoreCase = true) -> InferenceSourceType.IN_CLOUD
        else -> InferenceSourceType.UNKNOWN
    }
    InferenceSourceBadge(source = sourceType, modifier = modifier)
}

@Composable
private fun BadgePill(
    label: String,
    icon: ImageVector,
    bgColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = textColor,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}
