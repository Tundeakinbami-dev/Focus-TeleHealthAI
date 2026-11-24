package com.focustelehealth.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focustelehealth.app.ai.model.InferenceSourceType
import com.focustelehealth.app.ui.theme.SkyBlueDark
import com.focustelehealth.app.ui.theme.SkyBlueLight
import com.focustelehealth.app.ui.theme.StatusSuccess

@Composable
fun InferenceSourceBadge(
    source: InferenceSourceType,
    modifier: Modifier = Modifier
) {
    val isOnDevice = source == InferenceSourceType.ON_DEVICE
    val bgColor = if (isOnDevice) Color(0xFFDCFCE7) else SkyBlueLight
    val textColor = if (isOnDevice) Color(0xFF166534) else SkyBlueDark
    val icon = if (isOnDevice) Icons.Default.Memory else Icons.Default.Cloud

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
            text = if (isOnDevice) "On-Device (Gemini Nano)" else "Cloud (Gemini)",
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}
