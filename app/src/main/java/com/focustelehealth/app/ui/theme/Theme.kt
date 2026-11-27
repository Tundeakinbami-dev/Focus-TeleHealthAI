package com.focustelehealth.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val CameraPreviewHeight = 380.dp

private val LightColorScheme = lightColorScheme(
    primary = SkyBluePrimary,
    onPrimary = Color.White,
    secondary = SkyBlueSecondary,
    onSecondary = Color.White,
    background = BackgroundWhite,
    onBackground = TextSlateDark,
    surface = BackgroundWhite,
    onSurface = TextSlateDark,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSlateMuted,
    outline = SurfaceBorder
)

private val DarkColorScheme = darkColorScheme(
    primary = SkyBlueSecondary,
    onPrimary = Color.Black,
    secondary = SkyBluePrimary,
    onSecondary = Color.White,
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF334155),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF475569)
)

@Composable
fun FocusTelehealthTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
