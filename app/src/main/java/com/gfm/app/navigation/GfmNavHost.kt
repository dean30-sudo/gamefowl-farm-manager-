package com.gfm.app.navigation
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.gfm.app.ui.shell.FoundationScreen
import com.gfm.app.ui.shell.HomeScreen

@Composable
fun GfmNavHost(navController: NavHostController) {
    NavHost(navController = navController, startDestination = AppDestination.startDestination) {
        composable(AppDestination.Home.route) { HomeScreen() }
        composable(AppDestination.Birds.route) { FoundationScreen("Bird Management") }
        composable(AppDestination.Breeding.route) { FoundationScreen("Breeding & Pairing") }
        composable(AppDestination.Hatch.route) { FoundationScreen("Egg & Hatch") }
        composable(AppDestination.More.route) { FoundationScreen("More") }
    }
}
