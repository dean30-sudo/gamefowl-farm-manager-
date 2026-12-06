package com.dean.gamefowlmanager.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dean.gamefowlmanager.feature.birds.BirdsScreen
import com.dean.gamefowlmanager.feature.breeding.BreedingScreen
import com.dean.gamefowlmanager.feature.hatch.HatchScreen
import com.dean.gamefowlmanager.feature.health.HealthScreen
import com.dean.gamefowlmanager.feature.home.HomeScreen
import com.dean.gamefowlmanager.feature.inventory.InventoryScreen
import com.dean.gamefowlmanager.feature.more.MoreScreen
import com.dean.gamefowlmanager.feature.more.SettingsScreen
import com.dean.gamefowlmanager.feature.reports.ReportsScreen
import com.dean.gamefowlmanager.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GfmAppScaffold(activeFarmLabel: String?, activeOperatorLabel: String?, themeMode: ThemeMode, onThemeModeChange: (ThemeMode) -> Unit) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route
    val isSubRoute = currentRoute in setOf(MoreSubRoute.HEALTH, MoreSubRoute.INVENTORY, MoreSubRoute.FEEDING, MoreSubRoute.REPORTS, MoreSubRoute.SETTINGS)
    val topBarTitle = when (currentRoute) {
        MoreSubRoute.HEALTH -> stringResource(com.dean.gamefowlmanager.R.string.title_health)
        MoreSubRoute.INVENTORY -> stringResource(com.dean.gamefowlmanager.R.string.title_inventory)
        MoreSubRoute.FEEDING -> stringResource(com.dean.gamefowlmanager.R.string.title_feeding)
        MoreSubRoute.SETTINGS -> stringResource(com.dean.gamefowlmanager.R.string.settings_title)
        MoreSubRoute.REPORTS -> stringResource(com.dean.gamefowlmanager.R.string.title_reports)
        else -> stringResource(com.dean.gamefowlmanager.R.string.app_name)
    }
    fun navigateTopLevel(dest: AppDestination) { navController.navigate(dest.route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true; restoreState = true
    } }
    Scaffold(
        topBar = { TopAppBar(title = { Column {
            Text(topBarTitle, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!activeFarmLabel.isNullOrBlank()) Text(listOfNotNull(activeFarmLabel, activeOperatorLabel).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } }, navigationIcon = { if (isSubRoute) IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(com.dean.gamefowlmanager.R.string.action_back)) } }) },
        bottomBar = { NavigationBar { AppDestination.topLevel.forEach { dest ->
            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true || (dest == AppDestination.MORE && isSubRoute)
            val icon = when(dest) { AppDestination.HOME -> Icons.Outlined.Home; AppDestination.BIRDS -> Icons.Outlined.Pets; AppDestination.BREEDING -> Icons.Outlined.AccountTree; AppDestination.HATCH -> Icons.Outlined.Egg; AppDestination.MORE -> Icons.Outlined.Settings }
            NavigationBarItem(selected, { navigateTopLevel(dest) }, icon = { Icon(icon, contentDescription = stringResource(dest.labelRes)) }, label = { Text(stringResource(dest.labelRes)) })
        } } }
    ) { padding -> NavHost(navController, startDestination = AppDestination.HOME.route, modifier = Modifier.padding(padding)) {
        composable(AppDestination.HOME.route) { HomeScreen(onNavigateBirds = { navigateTopLevel(AppDestination.BIRDS) }, onNavigateBreeding = { navigateTopLevel(AppDestination.BREEDING) }, onNavigateHatch = { navigateTopLevel(AppDestination.HATCH) }, onNavigateHealth = { navController.navigate(MoreSubRoute.HEALTH) }, onNavigateInventory = { navController.navigate(MoreSubRoute.INVENTORY) }, onNavigateFeeding = { navController.navigate(MoreSubRoute.FEEDING) }, onNavigateReports = { navController.navigate(MoreSubRoute.REPORTS) }) }
        composable(AppDestination.BIRDS.route) { BirdsScreen(onNavigateHome = { navigateTopLevel(AppDestination.HOME) }) }
        composable(AppDestination.BREEDING.route) { BreedingScreen(onNavigateHome = { navigateTopLevel(AppDestination.HOME) }) }
        composable(AppDestination.HATCH.route) { HatchScreen(onNavigateHome = { navigateTopLevel(AppDestination.HOME) }) }
        composable(AppDestination.MORE.route) { MoreScreen({ navController.navigate(MoreSubRoute.HEALTH) }, { navController.navigate(MoreSubRoute.INVENTORY) }, { navController.navigate(MoreSubRoute.FEEDING) }, { navController.navigate(MoreSubRoute.REPORTS) }, { navController.navigate(MoreSubRoute.SETTINGS) }) }
        composable(MoreSubRoute.HEALTH) { HealthScreen(onNavigateHome = { navigateTopLevel(AppDestination.HOME) }) }
        composable(MoreSubRoute.INVENTORY) { InventoryScreen(onNavigateHome = { navigateTopLevel(AppDestination.HOME) }) }
        composable(MoreSubRoute.FEEDING) { InventoryScreen(onNavigateHome = { navigateTopLevel(AppDestination.HOME) }, initialTab = 2) }
        composable(MoreSubRoute.REPORTS) { ReportsScreen(onNavigateHome = { navigateTopLevel(AppDestination.HOME) }) }
        composable(MoreSubRoute.SETTINGS) { SettingsScreen(themeMode, onThemeModeChange) }
    } }
}
