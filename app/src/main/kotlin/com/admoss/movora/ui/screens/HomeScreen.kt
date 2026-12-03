package com.admoss.movora.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.data.entities.MediaType
import com.admoss.movora.navigation.Routes
import com.admoss.movora.ui.components.EmptyState
import com.admoss.movora.ui.components.PosterCard
import com.admoss.movora.ui.components.SectionRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

fun MediaItemEntity.displayTitle(): String =
    if (type == MediaType.EPISODE && seasonNumber != null && episodeNumber != null) "S$seasonNumber E$episodeNumber · $title" else title

/** Opens the item: a movie or episode goes straight to the player. */
fun NavController.play(item: MediaItemEntity) = navigate(Routes.player(item.id))

@Composable
fun HomeScreen(app: MovoraApp, nav: NavController) {
    val repo = app.repository
    val scope = rememberCoroutineScope()
    val continueWatching by repo.continueWatching().collectAsStateWithLifecycle(emptyList())
    val favorites by repo.favorites().collectAsStateWithLifecycle(emptyList())
    val recent by repo.recentlyAdded(20).collectAsStateWithLifecycle(emptyList())
    var progress by remember { mutableStateOf<Map<Long, Float>>(emptyMap()) }
    var scanning by remember { mutableStateOf(false) }

    LaunchedEffect(continueWatching) {
        progress = continueWatching.associate { item ->
            val p = repo.progressOf(item.id)
            item.id to (if (p != null && p.durationMs > 0) p.positionMs.toFloat() / p.durationMs else 0f)
        }
    }

    Column(Modifier.statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("MOVORA", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
            IconButton(
                enabled = !scanning,
                onClick = {
                    scope.launch {
                        scanning = true
                        runCatching { app.settings.storageFolderUri.first()?.let { repo.rebuildFromFolder(android.net.Uri.parse(it)) } }
                        scanning = false
                    }
                },
            ) { Icon(Icons.Filled.Refresh, contentDescription = "Rescan library") }
        }
        if (continueWatching.isEmpty() && favorites.isEmpty() && recent.isEmpty()) {
            EmptyState(
                "No media yet",
                "Add videos to your library folder and rescan, or receive a series from a friend.",
                Modifier.padding(top = 48.dp),
            ) {
                Button(onClick = { nav.navigate(Routes.RECEIVE) }) { Text("Receive") }
                OutlinedButton(onClick = { nav.navigate(Routes.LIBRARY) }) { Text("Library") }
            }
            return@Column
        }
        SectionRow("Continue watching", continueWatching, itemWidth = 160.dp) { item ->
            PosterCard(item.displayTitle(), item.posterUri, item.documentUri, progress = progress[item.id], onClick = { nav.play(item) })
        }
        SectionRow("Favorites", favorites) { item ->
            PosterCard(item.displayTitle(), item.posterUri, item.documentUri, onClick = { nav.play(item) })
        }
        SectionRow("Recently added", recent) { item ->
            PosterCard(item.displayTitle(), item.posterUri, item.documentUri, onClick = { nav.play(item) })
        }
    }
}
