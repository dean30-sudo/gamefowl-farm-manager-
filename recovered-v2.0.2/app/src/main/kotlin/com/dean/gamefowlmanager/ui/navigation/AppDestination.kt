package com.dean.gamefowlmanager.ui.navigation

import androidx.annotation.StringRes
import com.dean.gamefowlmanager.R

enum class AppDestination(
    val route: String,
    @StringRes val labelRes: Int
) {
    HOME("home", R.string.nav_home),
    BIRDS("birds", R.string.nav_birds),
    BREEDING("breeding", R.string.nav_breeding),
    HATCH("hatch", R.string.nav_hatch),
    MORE("more", R.string.nav_more);

    companion object {
        val topLevel: List<AppDestination> = listOf(HOME, BIRDS, BREEDING, HATCH, MORE)
    }
}

object MoreSubRoute {
    const val HEALTH = "more/health"
    const val INVENTORY = "more/inventory"
    const val FEEDING = "more/feeding"
    const val SETTINGS = "more/settings"
    const val REPORTS = "more/reports"
}
