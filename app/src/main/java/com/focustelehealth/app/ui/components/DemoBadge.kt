package com.focustelehealth.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focustelehealth.app.ui.theme.DemoOrange
import com.focustelehealth.app.ui.theme.DemoOrangeBg

/**
 * High-visibility banner/tag displaying DEMO DATA to prevent confusing synthetic readings with actual vitals.
 */
@Composable
fun DemoBadge(modifier: Modifier = Modifier) {
    Text(
        text = "DEMO DATA",
        color = DemoOrange,
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(DemoOrangeBg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
