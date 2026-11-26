package com.focustelehealth.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focustelehealth.app.sensing.SignalSample
import com.focustelehealth.app.sensing.TraceDiagnosticState
import com.focustelehealth.app.sensing.TraceQualityLevel
import com.focustelehealth.app.sensing.WaveformTraceType
import com.focustelehealth.app.ui.theme.*

/**
 * Real-time physiological waveform graph for SmartSpectra Pulse & Breathing traces.
 * Pre-allocates reusable Paths and Strokes to maintain smooth 60fps scrolling and drawing
 * while accurately surfacing noisy / `stable: false` stretches in amber warning.
 */
@Composable
fun LiveSignalGraph(
    samples: List<SignalSample>,
    selectedTraceType: WaveformTraceType,
    onSelectTraceType: (WaveformTraceType) -> Unit,
    diagnostic: TraceDiagnosticState,
    isScanning: Boolean,
    rateBpm: Int?,
    confidencePct: Int?,
    isValidationOk: Boolean,
    validationCodeName: String,
    isDemoMode: Boolean,
    hasAlternateBreathingSamples: Boolean = false,
    modifier: Modifier = Modifier
) {
    // Only run continuous heartbeat animation when actively scanning with clean signal (zero idle overhead)
    val animateHeart = isScanning && diagnostic.qualityLevel != TraceQualityLevel.NOISY_UNSTABLE
    val heartScale = if (animateHeart) {
        val infiniteTransition = rememberInfiniteTransition(label = "PulseAnimation")
        infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.22f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "HeartScale"
        ).value
    } else {
        1.0f
    }

    val unitLabel = if (selectedTraceType == WaveformTraceType.PULSE) "BPM" else "br/min"
    val primaryLineColor = when (diagnostic.qualityLevel) {
        TraceQualityLevel.GOOD_PERIODIC -> if ((confidencePct ?: 0) >= 75) StatusSuccess else SkyBluePrimary
        TraceQualityLevel.NOISY_UNSTABLE -> StatusWarning
        else -> SkyBluePrimary
    }

    val density = LocalDensity.current
    val fillPath = remember { Path() }
    val stablePath = remember { Path() }
    val warningPath = remember { Path() }
    val stableStroke = remember(density) {
        Stroke(width = with(density) { 2.5.dp.toPx() }, cap = StrokeCap.Round)
    }
    val warningStroke = remember(density) {
        Stroke(width = with(density) { 2.dp.toPx() }, cap = StrokeCap.Round)
    }
    val baselineStrokePx = remember(density) { with(density) { 1.5.dp.toPx() } }
    val headRadiusPx = remember(density) { with(density) { 4.dp.toPx() } }
    val gridColor = remember { Color(0xFF1E293B).copy(alpha = 0.55f) }

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = Color(0xFF0F172A)),
        border = BorderStroke(
            1.dp,
            if (diagnostic.qualityLevel == TraceQualityLevel.NOISY_UNSTABLE) {
                StatusWarning.copy(alpha = 0.7f)
            } else {
                SurfaceBorder
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Header: Trace Title & Rate Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (selectedTraceType == WaveformTraceType.PULSE) {
                            Icons.AutoMirrored.Filled.ShowChart
                        } else {
                            Icons.Default.Air
                        },
                        contentDescription = null,
                        tint = primaryLineColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = if (selectedTraceType == WaveformTraceType.PULSE) {
                                "Pulse Waveform (SmartSpectra)"
                            } else {
                                "Breathing Trace (Chest Motion)"
                            },
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = diagnostic.headline,
                            color = when (diagnostic.qualityLevel) {
                                TraceQualityLevel.GOOD_PERIODIC -> StatusSuccess
                                TraceQualityLevel.NOISY_UNSTABLE -> StatusWarning
                                TraceQualityLevel.ACQUIRING -> SkyBlueSecondary
                                TraceQualityLevel.STANDBY -> TextSlateMuted
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF1E293B))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = if (selectedTraceType == WaveformTraceType.PULSE) {
                            Icons.Default.Favorite
                        } else {
                            Icons.Default.Air
                        },
                        contentDescription = null,
                        tint = if (isScanning || rateBpm != null) {
                            if (selectedTraceType == WaveformTraceType.PULSE) Color(0xFFEF4444) else SkyBlueSecondary
                        } else {
                            TextSlateMuted
                        },
                        modifier = Modifier.size((14 * heartScale).dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (rateBpm != null) "$rateBpm $unitLabel" else "-- $unitLabel",
                        color = if (rateBpm != null) Color.White else TextSlateMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Trace Selector Tabs (Pulse Wave | Breathing Trace)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1E293B))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                WaveformTraceType.entries.forEach { traceOption ->
                    val selected = traceOption == selectedTraceType
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) SkyBluePrimary else Color.Transparent)
                            .clickable { onSelectTraceType(traceOption) }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = traceOption.label,
                            color = if (selected) Color.White else Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Waveform Canvas Container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF090D16))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val width = size.width
                    val height = size.height
                    val midY = height / 2f

                    // 1. Hospital monitor grid lines
                    val cols = 10
                    val rows = 5
                    for (i in 1 until cols) {
                        val x = i * (width / cols)
                        drawLine(gridColor, Offset(x, 0f), Offset(x, height), strokeWidth = 1f)
                    }
                    for (i in 1 until rows) {
                        val y = i * (height / rows)
                        drawLine(gridColor, Offset(0f, y), Offset(width, y), strokeWidth = 1f)
                    }

                    // 2. Plot real samples with 3 batched paths total (0 per-frame allocations)
                    if (samples.size >= 2 && diagnostic.shapeStats.hasSignalVariance) {
                        var minVal = Float.POSITIVE_INFINITY
                        var maxVal = Float.NEGATIVE_INFINITY
                        for (s in samples) {
                            if (s.value < minVal) minVal = s.value
                            if (s.value > maxVal) maxVal = s.value
                        }
                        val range = (maxVal - minVal).coerceAtLeast(0.002f)
                        val stepX = width / (samples.size - 1).coerceAtLeast(1)
                        val drawHeight = height * 0.74f
                        val verticalPad = height * 0.13f

                        fillPath.reset()
                        stablePath.reset()
                        warningPath.reset()

                        val firstY = height - (((samples[0].value - minVal) / range) * drawHeight + verticalPad)
                        fillPath.moveTo(0f, height)
                        fillPath.lineTo(0f, firstY)

                        var prevX = 0f
                        var prevY = firstY
                        var lastWasStable: Boolean? = null
                        var hasStableSegs = false
                        var hasWarningSegs = false
                        val forceWarningAll = diagnostic.qualityLevel == TraceQualityLevel.NOISY_UNSTABLE
                        val globalOk = isValidationOk || isDemoMode || !isScanning

                        for (i in 1 until samples.size) {
                            val sample = samples[i]
                            val x = i * stepX
                            val y = height - (((sample.value - minVal) / range) * drawHeight + verticalPad)
                            val midX = (prevX + x) * 0.5f

                            fillPath.cubicTo(midX, prevY, midX, y, x, y)

                            val segmentStable = !forceWarningAll && sample.stable && globalOk
                            val targetPath = if (segmentStable) {
                                hasStableSegs = true
                                stablePath
                            } else {
                                hasWarningSegs = true
                                warningPath
                            }
                            if (lastWasStable != segmentStable) {
                                targetPath.moveTo(prevX, prevY)
                            }
                            targetPath.cubicTo(midX, prevY, midX, y, x, y)
                            lastWasStable = segmentStable
                            prevX = x
                            prevY = y
                        }

                        fillPath.lineTo(prevX, height)
                        fillPath.close()

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    primaryLineColor.copy(alpha = if (isScanning) 0.25f else 0.14f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = height
                            )
                        )

                        if (hasStableSegs) {
                            drawPath(
                                path = stablePath,
                                color = primaryLineColor,
                                style = stableStroke
                            )
                        }
                        if (hasWarningSegs) {
                            drawPath(
                                path = warningPath,
                                color = StatusWarning,
                                style = warningStroke
                            )
                        }

                        if (isScanning) {
                            val headStable = !forceWarningAll && samples.last().stable && (isValidationOk || isDemoMode)
                            drawCircle(
                                color = if (headStable) Color(0xFF38BDF8) else StatusWarning,
                                radius = headRadiusPx,
                                center = Offset(prevX, prevY)
                            )
                        }
                    } else {
                        drawLine(
                            color = if (isScanning) SkyBluePrimary.copy(alpha = 0.5f) else Color(0xFF334155),
                            start = Offset(0f, midY),
                            end = Offset(width, midY),
                            strokeWidth = baselineStrokePx,
                            cap = StrokeCap.Round
                        )
                    }
                }

                if (samples.isEmpty() || !diagnostic.shapeStats.hasSignalVariance) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (!isScanning && samples.isEmpty()) {
                            Text(
                                text = "Sensor Standby",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Tap 'Start 30s Scan' to capture authentic SmartSpectra waveforms",
                                color = Color(0xFF64748B),
                                fontSize = 10.sp
                            )
                        } else if (!isScanning) {
                            Text(
                                text = "Flat / Low-Amplitude Signal",
                                color = StatusWarning,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Insufficient optical variation detected during capture",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp
                            )
                        } else if (selectedTraceType == WaveformTraceType.PULSE && hasAlternateBreathingSamples) {
                            Text(
                                text = "Waiting for SmartSpectra Pulse Trace...",
                                color = SkyBlueSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Live chest Breathing Trace is ready — tap 'Breathing Trace' tab above",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = SkyBluePrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Acquiring camera optical waveform...",
                                color = SkyBluePrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Analysis Window Confidence Progress (0% -> 100%)
            val confVal = (confidencePct ?: 0).coerceIn(0, 100)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Signal Confidence",
                        color = Color(0xFFCBD5E1),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (confidencePct != null) "$confVal% (rises toward 100%)" else "--%",
                        color = when {
                            confVal >= 75 -> StatusSuccess
                            confVal >= 40 -> SkyBlueSecondary
                            confidencePct != null -> StatusWarning
                            else -> TextSlateMuted
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { confVal / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = when {
                        confVal >= 75 -> StatusSuccess
                        confVal >= 40 -> SkyBluePrimary
                        else -> StatusWarning
                    },
                    trackColor = Color(0xFF1E293B)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isDemoMode || (isValidationOk && diagnostic.shapeStats.stableRatio >= 0.7f) -> StatusSuccess
                                    isScanning || samples.isNotEmpty() -> StatusWarning
                                    else -> Color(0xFF64748B)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Validation: $validationCodeName",
                        color = if (isValidationOk || isDemoMode) Color(0xFFCBD5E1) else StatusWarning,
                        fontSize = 10.sp
                    )
                }

                val stablePct = (diagnostic.shapeStats.stableRatio * 100).toInt()
                Text(
                    text = if (samples.isNotEmpty()) {
                        "Stable samples: $stablePct%"
                    } else {
                        "Periodicity check ready"
                    },
                    color = TextSlateMuted,
                    fontSize = 10.sp
                )
            }

            if (diagnostic.qualityLevel == TraceQualityLevel.NOISY_UNSTABLE) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(StatusWarning.copy(alpha = 0.14f))
                        .border(1.dp, StatusWarning.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = StatusWarning,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = diagnostic.detailMessage,
                                color = Color(0xFFFDE68A),
                                fontSize = 10.sp,
                                lineHeight = 14.sp
                            )
                            diagnostic.likelyCauses.take(3).forEach { cause ->
                                Text(
                                    text = "• $cause",
                                    color = Color(0xFFFEF3C7),
                                    fontSize = 10.sp,
                                    lineHeight = 13.sp
                                )
                            }
                        }
                    }
                }
            } else if (diagnostic.qualityLevel == TraceQualityLevel.GOOD_PERIODIC) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = StatusSuccess,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = diagnostic.detailMessage,
                        color = Color(0xFFA7F3D0),
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}
