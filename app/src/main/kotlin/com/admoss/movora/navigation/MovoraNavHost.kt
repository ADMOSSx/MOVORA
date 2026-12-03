package com.admoss.movora.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.admoss.movora.MovoraApp
import com.admoss.movora.ui.screens.CollectionDetailScreen
import com.admoss.movora.ui.screens.CollectionsScreen
import com.admoss.movora.ui.screens.ComingSoonScreen
import com.admoss.movora.ui.screens.HomeScreen
import com.admoss.movora.ui.screens.LibraryScreen
import com.admoss.movora.ui.screens.OnboardingScreen
import com.admoss.movora.ui.screens.SeriesDetailScreen
import com.admoss.movora.ui.screens.SettingsScreen
import kotlinx.coroutines.flow.first

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

private val bottomItems = listOf(
    BottomItem(Routes.HOME, "Home", Icons.Filled.Home),
    BottomItem(Routes.LIBRARY, "Library", Icons.Filled.PlayArrow),
    BottomItem(Routes.SHARE, "Share", Icons.Filled.Share),
    BottomItem(Routes.COLLECTIONS, "Collections", Icons.Filled.Favorite),
    BottomItem(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
)

@Composable
fun MovoraNavHost(app: MovoraApp) {
    val nav = rememberNavController()
    val start by produceState<String?>(null) {
        value = if (app.settings.storageFolderUri.first() == null) Routes.ONBOARDING else Routes.HOME
    }
    val destination = start
    if (destination == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    Scaffold(
        bottomBar = {
            if (bottomItems.any { it.route == route }) {
                NavigationBar {
                    bottomItems.forEach { item ->
                        NavigationBarItem(
                            selected = route == item.route,
                            onClick = {
                                nav.navigate(item.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label, style = MaterialTheme.typography.labelLarge) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = destination, modifier = Modifier.padding(padding)) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(app) { nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } }
            }
            composable(Routes.HOME) { HomeScreen(app, nav) }
            composable(Routes.LIBRARY) { LibraryScreen(app, nav) }
            composable(Routes.COLLECTIONS) { CollectionsScreen(app, nav) }
            composable(Routes.SETTINGS) { SettingsScreen(app, nav) }
            composable(Routes.SERIES, listOf(navArgument("id") { type = NavType.LongType })) { SeriesDetailScreen(app, nav, it.arguments!!.getLong("id")) }
            composable(Routes.COLLECTION, listOf(navArgument("id") { type = NavType.LongType })) { CollectionDetailScreen(app, nav, it.arguments!!.getLong("id")) }
            // Replaced by the real screens in the next tasks.
            composable(Routes.SHARE) { ComingSoonScreen("Share") }
            composable(Routes.SEND) { ComingSoonScreen("Send") }
            composable(Routes.RECEIVE) { ComingSoonScreen("Receive") }
            composable(Routes.TRANSFER) { ComingSoonScreen("Transfer") }
            composable(Routes.DIAGNOSTICS) { ComingSoonScreen("Sharing diagnostics") }
            composable(Routes.BENCHMARK) { ComingSoonScreen("Benchmark") }
            composable(Routes.PLAYER, listOf(navArgument("id") { type = NavType.LongType })) { ComingSoonScreen("Player") }
            composable(Routes.SHARE_SERIES, listOf(navArgument("id") { type = NavType.LongType })) { ComingSoonScreen("Share series") }
            composable(Routes.SHARE_MOVIE, listOf(navArgument("id") { type = NavType.LongType })) { ComingSoonScreen("Share movie") }
            composable(Routes.SHARE_COLLECTION, listOf(navArgument("id") { type = NavType.LongType })) { ComingSoonScreen("Share collection") }
        }
    }
}
