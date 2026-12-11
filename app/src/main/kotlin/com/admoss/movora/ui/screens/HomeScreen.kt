package com.admoss.movora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.data.entities.MediaType
import com.admoss.movora.navigation.Routes
import com.admoss.movora.ui.components.EmptyState
import com.admoss.movora.ui.components.PosterCard
import com.admoss.movora.ui.components.PosterImage
import com.admoss.movora.ui.components.SectionRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

fun MediaItemEntity.displayTitle(): String =
    if (type == MediaType.EPISODE && seasonNumber != null && episodeNumber != null) "S$seasonNumber E$episodeNumber · $title" else title

/** Opens the item: a movie or episode goes straight to the player. */
fun NavController.play(item: MediaItemEntity) = navigate(Routes.player(item.id))

fun NavController.openMedia(item: MediaItemEntity) {
    if (item.type == MediaType.MOVIE) navigate(Routes.movie(item.id)) else play(item)
}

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

    val featured = continueWatching.firstOrNull() ?: recent.firstOrNull() ?: favorites.firstOrNull()
    val featuredIsContinue = featured != null && continueWatching.any { it.id == featured.id }
    val featuredLabel = when {
        featuredIsContinue -> "PICK UP WHERE YOU LEFT OFF"
        recent.isNotEmpty() && featured?.id == recent.firstOrNull()?.id -> "RECENTLY ADDED"
        else -> "FROM YOUR LIBRARY"
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("MOVORA", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                Text(
                    "YOUR MEDIA. YOUR WORLD.",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = { nav.navigate(Routes.LIBRARY) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add media", style = MaterialTheme.typography.labelLarge)
                }
                IconButton(
                    enabled = !scanning,
                    onClick = {
                        scope.launch {
                            scanning = true
                            runCatching {
                                app.settings.storageFolderUri.first()?.let {
                                    repo.rebuildFromFolder(android.net.Uri.parse(it))
                                }
                            }
                            scanning = false
                        }
                    },
                ) {
                    if (scanning) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Rescan library")
                    }
                }
            }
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

        featured?.let { item ->
            FeaturedMediaCard(
                item = item,
                eyebrow = featuredLabel,
                actionLabel = if (featuredIsContinue) "Continue watching" else "Play now",
                progress = progress[item.id],
                onClick = { nav.openMedia(item) },
            )
        }

        SectionRow("Continue watching", continueWatching.filterNot { it.id == featured?.id }, itemWidth = 148.dp) { item ->
            PosterCard(item.displayTitle(), item.posterUri, item.documentUri, progress = progress[item.id], onClick = { nav.openMedia(item) })
        }
        SectionRow("Favorites", favorites.filterNot { it.id == featured?.id }) { item ->
            PosterCard(item.displayTitle(), item.posterUri, item.documentUri, onClick = { nav.openMedia(item) })
        }
        SectionRow("Recently added", recent.filterNot { it.id == featured?.id }) { item ->
            PosterCard(item.displayTitle(), item.posterUri, item.documentUri, onClick = { nav.openMedia(item) })
        }
    }
}

@Composable
private fun FeaturedMediaCard(
    item: MediaItemEntity,
    eyebrow: String,
    actionLabel: String,
    progress: Float?,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .height(260.dp)
            .clip(RoundedCornerShape(28.dp)),
    ) {
        PosterImage(item.title, item.posterUri, item.documentUri, Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xF20A0A0E)),
                        startY = 70f,
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                eyebrow,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.48f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                item.title,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 25.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.type == MediaType.EPISODE && item.seasonNumber != null && item.episodeNumber != null) {
                Text(
                    "Season ${item.seasonNumber} · Episode ${item.episodeNumber}",
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text("Ready when you are.", color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = onClick) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(actionLabel)
            }
            if (progress != null && progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    trackColor = Color.White.copy(alpha = 0.24f),
                )
            }
        }
    }
}
