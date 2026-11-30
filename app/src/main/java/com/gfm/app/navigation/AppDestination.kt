package com.gfm.app.navigation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.ui.graphics.vector.ImageVector

sealed class AppDestination(val route: String, val label: String, val icon: ImageVector) {
    data object Home : AppDestination("home", "Home", Icons.Outlined.Home)
    data object Birds : AppDestination("birds", "Birds", Icons.Outlined.Pets)
    data object Breeding : AppDestination("breeding", "Breeding", Icons.Outlined.FavoriteBorder)
    data object Hatch : AppDestination("hatch", "Hatch", Icons.Outlined.Eco)
    data object More : AppDestination("more", "More", Icons.Outlined.MoreHoriz)

    companion object {
        val bottomBar = listOf(Home, Birds, Breeding, Hatch, More)
        val startDestination: String = Home.route
    }
}
