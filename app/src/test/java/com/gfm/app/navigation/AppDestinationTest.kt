package com.gfm.app.navigation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDestinationTest {
    @Test fun bottomNavigationHasFiveUniqueRoutesInApprovedOrder() {
        val destinations = AppDestination.bottomBar
        assertEquals(5, destinations.size)
        assertEquals(listOf("home", "birds", "breeding", "hatch", "more"), destinations.map { it.route })
        assertEquals(destinations.size, destinations.map { it.route }.toSet().size)
    }

    @Test fun homeIsTheStartDestination() {
        assertTrue(AppDestination.bottomBar.first() is AppDestination.Home)
        assertEquals("home", AppDestination.startDestination)
    }
}
