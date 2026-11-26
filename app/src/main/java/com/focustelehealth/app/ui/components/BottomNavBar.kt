package com.focustelehealth.app.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.focustelehealth.app.ui.navigation.NavDestination
import com.focustelehealth.app.ui.theme.BackgroundWhite
import com.focustelehealth.app.ui.theme.SkyBlueLight
import com.focustelehealth.app.ui.theme.SkyBluePrimary
import com.focustelehealth.app.ui.theme.TextSlateDark
import com.focustelehealth.app.ui.theme.TextSlateMuted

@Composable
fun BottomNavBar(
    currentRoute: String,
    onNavigate: (NavDestination) -> Unit
) {
    NavigationBar(
        containerColor = BackgroundWhite,
        tonalElevation = 8.dp
    ) {
        NavDestination.items.filterNotNull().forEach { screen ->
            val selected = currentRoute == screen.route
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(screen) },
                icon = {
                    Icon(
                        imageVector = screen.icon,
                        contentDescription = screen.title
                    )
                },
                label = { Text(screen.title) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = SkyBluePrimary,
                    selectedTextColor = SkyBluePrimary,
                    unselectedIconColor = TextSlateMuted,
                    unselectedTextColor = TextSlateMuted,
                    indicatorColor = SkyBlueLight
                )
            )
        }
    }
}
