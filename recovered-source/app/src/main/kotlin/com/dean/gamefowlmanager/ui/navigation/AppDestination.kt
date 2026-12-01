package com.dean.gamefowlmanager.ui.navigation

enum class AppDestination(
    val route: String,
    val label: String
) {
    HOME("home", "Home"),
    BIRDS("birds", "Birds"),
    BREEDING("breeding", "Breeding"),
    HATCH("hatch", "Hatch"),
    MORE("more", "More");

    companion object {
        val topLevel: List<AppDestination> = listOf(HOME, BIRDS, BREEDING, HATCH, MORE)
    }
}

object MoreSubRoute {
    const val HEALTH = "more/health"
    const val INVENTORY = "more/inventory"
    const val REPORTS = "more/reports"
}

