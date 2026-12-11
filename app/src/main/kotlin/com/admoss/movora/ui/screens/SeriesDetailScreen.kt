package com.admoss.movora.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.player.PlaybackPolicies
import com.admoss.movora.core.transfer.TransferMath
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.data.entities.PlaybackProgressEntity
import com.admoss.movora.navigation.Routes
import com.admoss.movora.ui.components.EmptyState
import com.admoss.movora.ui.components.PosterImage
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeriesDetailScreen(app: MovoraApp, nav: NavController, seriesId: Long) {
    val scope = rememberCoroutineScope()
    val shows by app.repository.shows().collectAsStateWithLifecycle(emptyList())
    val show = shows.firstOrNull { it.series.id == seriesId }
    var seasonIndex by remember { mutableIntStateOf(0) }
    var progress by remember { mutableStateOf<Map<Long, PlaybackProgressEntity>>(emptyMap()) }
    var moving by remember { mutableStateOf<MediaItemEntity?>(null) }

    LaunchedEffect(show) {
        progress = show?.seasons?.flatMap { it.episodes }?.mapNotNull { e -> app.repository.progressOf(e.id)?.let { e.id to it } }?.toMap() ?: emptyMap()
    }
    if (show == null) {
        EmptyState("Series not found", "It may have been removed from your library folder.")
        return
    }
    val season = show.seasons.getOrNull(seasonIndex.coerceIn(0, show.seasons.lastIndex))
    val allEpisodes = show.seasons.flatMap { it.episodes }
    // Continue where you left off: the most recently watched episode that is not finished, otherwise the first one.
    val resumeTarget = allEpisodes
        .mapNotNull { e -> progress[e.id]?.takeIf { !PlaybackPolicies.isFinished(it.positionMs, it.durationMs) && it.positionMs >= PlaybackPolicies.MIN_RESUME_MS }?.let { e to it } }
        .maxByOrNull { it.second.lastWatchedAt }?.first ?: allEpisodes.firstOrNull()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(show.series.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1)
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PosterImage(show.series.title, show.series.posterUri, allEpisodes.firstOrNull()?.documentUri, Modifier.width(120.dp).height(180.dp).clip(RoundedCornerShape(20.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${show.seasons.size} season${if (show.seasons.size == 1) "" else "s"} · ${allEpisodes.size} episodes", color = MaterialTheme.colorScheme.onSurfaceVariant)
                show.series.overview?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 4) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(modifier = Modifier.weight(1f), enabled = resumeTarget != null, onClick = { resumeTarget?.let { nav.play(it) } }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Text(if (progress.isEmpty()) "Play" else "Continue")
                    }
                    FilledTonalIconButton(onClick = { nav.navigate(Routes.shareSeries(seriesId)) }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share")
                    }
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(show.seasons.size) { i ->
                val n = show.seasons[i].number
                FilterChip(selected = i == seasonIndex, onClick = { seasonIndex = i }, label = { Text(if (n == 0) "Specials" else "Season $n") })
            }
        }
        LazyColumn(contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            items(season?.episodes ?: emptyList(), key = { it.id }) { e ->
                val p = progress[e.id]
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .combinedClickable(onClick = { nav.play(e) }, onLongClick = { moving = e }).padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${e.episodeNumber ?: "–"}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(40.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(TransferMath.bytesText(e.sizeBytes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (p != null && p.durationMs > 0) {
                        LinearProgressIndicator(progress = { (p.positionMs.toFloat() / p.durationMs).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(3.dp).clip(CircleShape))
                    }
                }
            }
            item { Text("Hold an episode to move it to another season or number.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
        }
    }
    moving?.let { item ->
        MoveEpisodeDialog(item, onDismiss = { moving = null }) { s, ep -> scope.launch { app.repository.moveEpisode(item.id, s, ep) }; moving = null }
    }
}

@Composable
private fun MoveEpisodeDialog(item: MediaItemEntity, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    var season by remember { mutableStateOf((item.seasonNumber ?: 1).toString()) }
    var episode by remember { mutableStateOf((item.episodeNumber ?: 1).toString()) }
    val s = season.toIntOrNull()
    val e = episode.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move episode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(item.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(season, { season = it.filter(Char::isDigit).take(3) }, label = { Text("Season (0 = specials)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(episode, { episode = it.filter(Char::isDigit).take(3) }, label = { Text("Episode") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = { TextButton(enabled = s != null && e != null && e >= 1, onClick = { onConfirm(s!!, e!!) }) { Text("Move") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
