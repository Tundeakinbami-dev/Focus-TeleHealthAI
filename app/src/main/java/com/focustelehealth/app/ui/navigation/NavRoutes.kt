package com.focustelehealth.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 5 primary navigation destinations for Focus Telehealth AI.
 */
sealed class NavDestination(
    val route: String,
    val title: String,
    val icon: ImageVector
) {
    data object Overview : NavDestination("overview", "Overview", Icons.Default.Home)
    data object FocusSense : NavDestination("focus_sense", "Focus Sense", Icons.Default.SelfImprovement)
    data object SentinelSafety : NavDestination("sentinel_safety", "Sentinel Safety", Icons.Default.Security)
    data object SignalMonitor : NavDestination("signal_monitor", "Signal Monitor", Icons.Default.Favorite)
    data object PrivacyCentre : NavDestination("privacy_centre", "Privacy Centre", Icons.Default.Lock)

    companion object {
        val items: List<NavDestination> by lazy {
            listOf(Overview, FocusSense, SentinelSafety, SignalMonitor, PrivacyCentre)
        }
    }
}
