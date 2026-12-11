package com.admoss.movora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.player.PlaybackPolicies
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.navigation.Routes
import com.admoss.movora.ui.components.EmptyState
import com.admoss.movora.ui.components.PosterImage
import kotlinx.coroutines.launch

@Composable
fun MovieDetailScreen(app: MovoraApp, nav: NavController, movieId: Long) {
    val scope = rememberCoroutineScope()
    val movies by app.repository.movies().collectAsStateWithLifecycle(emptyList())
    val favoriteIds by app.repository.favoriteIds().collectAsStateWithLifecycle(emptyList())
    val movie = movies.firstOrNull { it.id == movieId }
    var progress by remember(movieId) { mutableStateOf<com.admoss.movora.data.entities.PlaybackProgressEntity?>(null) }
    var showActions by remember { mutableStateOf(false) }

    LaunchedEffect(movieId, movie) {
        progress = movie?.let { app.repository.progressOf(it.id) }
    }

    if (movie == null) {
        EmptyState("Movie not found", "It may have been removed from your library folder.")
        return
    }

    val isFavorite = movie.id in favoriteIds
    val watchedFraction = progress?.takeIf { it.durationMs > 0 }?.let {
        (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f)
    }
    val hasProgress = watchedFraction != null && watchedFraction > 0f &&
        !PlaybackPolicies.isFinished(progress!!.positionMs, progress!!.durationMs)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { nav.popBackStack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text("YOUR MOVIE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.5.sp)
                Text(movie.title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            }
            IconButton(onClick = { showActions = true }) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = "More actions")
            }
        }

        Column(
            Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PosterImage(
                movie.title,
                movie.posterUri,
                movie.documentUri,
                Modifier.fillMaxWidth(0.68f).weight(1f, fill = false)
                    .height(340.dp).clip(RoundedCornerShape(26.dp)),
            )

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(movie.title, style = MaterialTheme.typography.headlineMedium)
                Text(
                    "MOVIE  ·  ${formatDuration(movie.durationMs)}  ·  ${formatFileSize(movie.sizeBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.5.sp,
                )
                if (hasProgress) {
                    Text("Continue from ${PlaybackPolicies.clock(progress!!.positionMs)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { watchedFraction ?: 0f },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(8.dp)),
                    )
                } else if (progress != null && PlaybackPolicies.isFinished(progress!!.positionMs, progress!!.durationMs)) {
                    Text("Watched", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                } else {
                    Text("Ready when you are.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { nav.play(movie) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (hasProgress) "Continue watching" else "Play movie")
                }
                FilledTonalIconButton(
                    onClick = { scope.launch { app.repository.setFavorite(movie.id, !isFavorite) } },
                    modifier = Modifier.size(52.dp),
                ) {
                    Icon(
                        if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                FilledTonalIconButton(
                    onClick = { nav.navigate(Routes.shareMovie(movie.id)) },
                    modifier = Modifier.size(52.dp),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "Share movie")
                }
            }
            OutlinedButton(onClick = { showActions = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("More options")
            }
        }
    }

    if (showActions) {
        ItemActionsDialog(app, nav, movie, onDismiss = { showActions = false })
    }
}

private fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "Duration unknown"
    val totalMinutes = durationMs / 60_000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Size unknown"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0)
    else String.format(java.util.Locale.US, "%.0f MB", mb)
}
