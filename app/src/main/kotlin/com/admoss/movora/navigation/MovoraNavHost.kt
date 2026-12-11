package com.admoss.movora.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.admoss.movora.MovoraApp
import com.admoss.movora.ui.screens.BenchmarkScreen
import com.admoss.movora.ui.screens.CollectionDetailScreen
import com.admoss.movora.ui.screens.CollectionsScreen
import com.admoss.movora.ui.screens.DiagnosticsScreen
import com.admoss.movora.ui.screens.HomeScreen
import com.admoss.movora.ui.screens.LibraryScreen
import com.admoss.movora.ui.screens.MovieDetailScreen
import com.admoss.movora.ui.screens.OnboardingScreen
import com.admoss.movora.ui.screens.PlayerScreen
import com.admoss.movora.ui.screens.ReceiveScreen
import com.admoss.movora.ui.screens.SendScreen
import com.admoss.movora.ui.screens.SeriesDetailScreen
import com.admoss.movora.ui.screens.ShareHubScreen
import com.admoss.movora.ui.screens.ShareKind
import com.admoss.movora.ui.screens.ShareScreen
import com.admoss.movora.ui.screens.TransferScreen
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
                FloatingNavBar(route) { item ->
                    nav.navigate(item.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = destination, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(app) { nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } }
            }
            composable(Routes.HOME) { HomeScreen(app, nav) }
            composable(Routes.LIBRARY) { LibraryScreen(app, nav) }
            composable(Routes.COLLECTIONS) { CollectionsScreen(app, nav) }
            composable(Routes.SETTINGS) { SettingsScreen(app, nav) }
            composable(Routes.SERIES, listOf(navArgument("id") { type = NavType.LongType })) { SeriesDetailScreen(app, nav, it.arguments!!.getLong("id")) }
            composable(Routes.MOVIE, listOf(navArgument("id") { type = NavType.LongType })) { MovieDetailScreen(app, nav, it.arguments!!.getLong("id")) }
            composable(Routes.COLLECTION, listOf(navArgument("id") { type = NavType.LongType })) { CollectionDetailScreen(app, nav, it.arguments!!.getLong("id")) }
            composable(Routes.SHARE) { ShareHubScreen(app, nav) }
            composable(Routes.SEND) { SendScreen(app, nav) }
            composable(Routes.RECEIVE) { ReceiveScreen(app, nav) }
            composable(Routes.TRANSFER) { TransferScreen(app, nav) }
            composable(Routes.PLAYER, listOf(navArgument("id") { type = NavType.LongType })) { PlayerScreen(app, nav, it.arguments!!.getLong("id")) }
            composable(Routes.SHARE_SERIES, listOf(navArgument("id") { type = NavType.LongType })) { ShareScreen(app, nav, ShareKind.SERIES, it.arguments!!.getLong("id")) }
            composable(Routes.SHARE_MOVIE, listOf(navArgument("id") { type = NavType.LongType })) { ShareScreen(app, nav, ShareKind.MOVIE, it.arguments!!.getLong("id")) }
            composable(Routes.SHARE_COLLECTION, listOf(navArgument("id") { type = NavType.LongType })) { ShareScreen(app, nav, ShareKind.COLLECTION, it.arguments!!.getLong("id")) }
            composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(app, nav) }
            composable(Routes.BENCHMARK) { BenchmarkScreen(app, nav) }
        }
    }
}

/** A floating pill: the selected destination expands into an amber capsule with its label, the others stay icon-only. */
@Composable
private fun FloatingNavBar(route: String?, onSelect: (BottomItem) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shadowElevation = 12.dp,
        ) {
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                bottomItems.forEach { item ->
                    val selected = route == item.route
                    val tint by animateColorAsState(if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, label = "navTint")
                    val fill by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, label = "navFill")
                    Row(
                        Modifier.height(48.dp).clip(CircleShape).background(fill)
                            .clickable(role = Role.Tab, onClick = { onSelect(item) })
                            .padding(horizontal = if (selected) 16.dp else 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(item.icon, contentDescription = item.label, tint = tint, modifier = Modifier.size(24.dp))
                        AnimatedVisibility(selected, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                            Text(item.label, color = tint, style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, letterSpacing = 0.sp), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
    }
}
