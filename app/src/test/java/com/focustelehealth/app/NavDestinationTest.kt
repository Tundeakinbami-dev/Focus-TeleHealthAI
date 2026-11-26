package com.focustelehealth.app

import com.focustelehealth.app.ui.navigation.NavDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class NavDestinationTest {

    @Test
    fun itemsAreNonNullAndContainAllDestinations() {
        val items = NavDestination.items
        assertEquals(5, items.size)
        items.forEach { dest ->
            assertNotNull("Navigation destination should not be null", dest)
            assertNotNull("Route should not be null", dest.route)
        }
    }

    @Test
    fun accessSubclassBeforeItemsDoesNotCauseNullInItems() {
        // Access a child data object first (the exact launch pattern that triggered the crash)
        val overviewRoute = NavDestination.Overview.route
        assertNotNull(overviewRoute)

        val items = NavDestination.items
        assertEquals(5, items.size)
        assertEquals(NavDestination.Overview, items[0])
        assertEquals("overview", items[0].route)
    }
}
