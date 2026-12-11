package com.admoss.movora.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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
    BottomItem(Routes.COLLECTIONS, "Favorite", Icons.Filled.FavoriteBorder),
    BottomItem(Routes.LIBRARY, "Search", Icons.Filled.Search),
    BottomItem(Routes.HOME, "Home", Icons.Filled.Home),
    BottomItem(Routes.SHARE, "Share", Icons.Filled.Share),
    BottomItem(Routes.SETTINGS, "Profile", Icons.Filled.Person),
)

private val bottomBarRoutes = setOf(
    Routes.HOME,
    Routes.LIBRARY,
    Routes.SHARE,
    Routes.COLLECTIONS,
    Routes.SETTINGS,
    Routes.SERIES,
    Routes.MOVIE,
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
    val selectedRoute = when (route) {
        Routes.SERIES, Routes.MOVIE -> Routes.HOME
        else -> route
    }

    Scaffold(
        bottomBar = {
            if (route != null && route in bottomBarRoutes) {
                FigmaBottomNavBar(selectedRoute) { item ->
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
            composable(Routes.SERIES, listOf(navArgument("id") { type = NavType.LongType })) {
                SeriesDetailScreen(app, nav, it.arguments!!.getLong("id"))
            }
            composable(Routes.MOVIE, listOf(navArgument("id") { type = NavType.LongType })) {
                MovieDetailScreen(app, nav, it.arguments!!.getLong("id"))
            }
            composable(Routes.COLLECTION, listOf(navArgument("id") { type = NavType.LongType })) {
                CollectionDetailScreen(app, nav, it.arguments!!.getLong("id"))
            }
            composable(Routes.SHARE) { ShareHubScreen(app, nav) }
            composable(Routes.SEND) { SendScreen(app, nav) }
            composable(Routes.RECEIVE) { ReceiveScreen(app, nav) }
            composable(Routes.TRANSFER) { TransferScreen(app, nav) }
            composable(Routes.PLAYER, listOf(navArgument("id") { type = NavType.LongType })) {
                PlayerScreen(app, nav, it.arguments!!.getLong("id"))
            }
            composable(Routes.SHARE_SERIES, listOf(navArgument("id") { type = NavType.LongType })) {
                ShareScreen(app, nav, ShareKind.SERIES, it.arguments!!.getLong("id"))
            }
            composable(Routes.SHARE_MOVIE, listOf(navArgument("id") { type = NavType.LongType })) {
                ShareScreen(app, nav, ShareKind.MOVIE, it.arguments!!.getLong("id"))
            }
            composable(Routes.SHARE_COLLECTION, listOf(navArgument("id") { type = NavType.LongType })) {
                ShareScreen(app, nav, ShareKind.COLLECTION, it.arguments!!.getLong("id"))
            }
            composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(app, nav) }
            composable(Routes.BENCHMARK) { BenchmarkScreen(app, nav) }
        }
    }
}

/** Five icon-and-label destinations, matching the compact bottom navigation in the shared Figma screens. */
@Composable
private fun FigmaBottomNavBar(route: String?, onSelect: (BottomItem) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color(0xFF131313),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        shadowElevation = 8.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(75.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            bottomItems.forEach { item ->
                val selected = route == item.route
                val tint = if (selected) Color(0xFFFF3D00) else Color(0xFF9DB2CE)
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(role = Role.Tab, onClick = { onSelect(item) })
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(item.icon, contentDescription = item.label, tint = tint, modifier = Modifier.size(24.dp))
                    Text(
                        item.label,
                        color = tint,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
