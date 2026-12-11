package com.admoss.movora.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private val NowPlayingOrange = Color(0xFFFF3D00)
private val NowPlayingGreen = Color(0xFF23CD55)
private val NowPlayingBackground = Color(0xFF131313)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeriesDetailScreen(app: MovoraApp, nav: NavController, seriesId: Long) {
    val scope = rememberCoroutineScope()
    val shows by app.repository.shows().collectAsStateWithLifecycle(emptyList())
    val show = shows.firstOrNull { it.series.id == seriesId }
    var seasonIndex by remember(seriesId) { mutableIntStateOf(0) }
    var progress by remember(seriesId) { mutableStateOf<Map<Long, PlaybackProgressEntity>>(emptyMap()) }
    var moving by remember { mutableStateOf<MediaItemEntity?>(null) }

    LaunchedEffect(show) {
        progress = show?.seasons?.flatMap { it.episodes }
            ?.mapNotNull { episode -> app.repository.progressOf(episode.id)?.let { episode.id to it } }
            ?.toMap() ?: emptyMap()
    }

    if (show == null) {
        EmptyState("Series not found", "It may have been removed from your library folder.")
        return
    }

    val allEpisodes = show.seasons.flatMap { it.episodes }
    // Continue from the most recently watched unfinished episode, or start with the first available one.
    val resumeTarget = allEpisodes
        .mapNotNull { episode ->
            progress[episode.id]
                ?.takeIf {
                    !PlaybackPolicies.isFinished(it.positionMs, it.durationMs) &&
                        it.positionMs >= PlaybackPolicies.MIN_RESUME_MS
                }
                ?.let { episode to it }
        }
        .maxByOrNull { it.second.lastWatchedAt }?.first
        ?: allEpisodes.firstOrNull()

    LaunchedEffect(seriesId, resumeTarget?.seasonNumber) {
        resumeTarget?.seasonNumber?.let { number ->
            show.seasons.indexOfFirst { it.number == number }
                .takeIf { it >= 0 }
                ?.let { seasonIndex = it }
        }
    }

    val season = show.seasons.getOrNull(seasonIndex.coerceIn(0, show.seasons.lastIndex))
    val resumeProgress = resumeTarget?.let { progress[it.id] }
    val watchedFraction = resumeProgress
        ?.takeIf { it.durationMs > 0L }
        ?.let { (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) }
        ?: 0f
    val isResuming = resumeProgress != null &&
        resumeProgress.positionMs >= PlaybackPolicies.MIN_RESUME_MS &&
        !PlaybackPolicies.isFinished(resumeProgress.positionMs, resumeProgress.durationMs)

    LazyColumn(
        Modifier.fillMaxSize().background(NowPlayingBackground),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "hero") {
            Box(Modifier.fillMaxWidth().height(700.dp)) {
                PosterImage(
                    show.series.title,
                    show.series.posterUri,
                    resumeTarget?.documentUri ?: allEpisodes.firstOrNull()?.documentUri,
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(626.dp),
                )
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(626.dp).background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0x44000000),
                                NowPlayingBackground,
                            ),
                            startY = 300f,
                            endY = 626f,
                        ),
                    ),
                )

                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .statusBarsPadding().padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { nav.navigate(Routes.shareSeries(seriesId)) }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share series", tint = Color.White)
                    }
                }

                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(start = 28.dp, end = 28.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Text(
                        resumeTarget?.seasonNumber?.takeIf { it > 0 }?.let { "New season $it" } ?: "Your series",
                        color = NowPlayingGreen,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        show.series.title,
                        color = NowPlayingOrange,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        MetadataPill("TV series")
                        MetadataPill("${show.seasons.size} seasons")
                        MetadataPill("${allEpisodes.size} episodes")
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            resumeTarget?.let { episode ->
                                "S${episode.seasonNumber ?: 1}:E${episode.episodeNumber ?: 1}  “${episode.title}”"
                            } ?: "Choose an episode to start",
                            color = Color.White,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                        resumeTarget?.durationMs?.takeIf { it > 0L }?.let {
                            Text("${(it / 60_000L).coerceAtLeast(1L)} min", color = Color.White, fontSize = 14.sp)
                        }
                    }
                    LinearProgressIndicator(
                        progress = { watchedFraction },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = NowPlayingOrange,
                        trackColor = Color.White.copy(alpha = 0.18f),
                    )
                    Button(
                        onClick = { resumeTarget?.let { nav.play(it) } },
                        modifier = Modifier.fillMaxWidth().height(60.dp),
                        enabled = resumeTarget != null,
                        shape = RoundedCornerShape(19.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NowPlayingOrange,
                            contentColor = Color.White,
                            disabledContainerColor = NowPlayingOrange.copy(alpha = 0.35f),
                            disabledContentColor = Color.White.copy(alpha = 0.7f),
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            if (isResuming) "keep watching" else "start watching",
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Light,
                        )
                    }
                }
            }
        }

        show.series.overview?.takeIf { it.isNotBlank() }?.let { overview ->
            item(key = "overview") {
                Text(
                    overview,
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    color = Color(0xFFCBC8C8),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item(key = "seasons-title") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "SEASONS",
                    color = NowPlayingOrange,
                    style = MaterialTheme.typography.labelLarge,
                    letterSpacing = 1.3.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${allEpisodes.size} episodes",
                    color = Color(0xFF9DB2CE),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        item(key = "season-selector") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(show.seasons.size) { index ->
                    val number = show.seasons[index].number
                    FilterChip(
                        selected = index == seasonIndex,
                        onClick = { seasonIndex = index },
                        label = { Text(if (number == 0) "Specials" else "Season $number") },
                    )
                }
            }
        }

        item(key = "episodes-title") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("EPISODES", color = Color(0xFFCBC8C8), style = MaterialTheme.typography.labelLarge, letterSpacing = 1.2.sp)
                Spacer(Modifier.weight(1f))
                Text("${season?.episodes?.size ?: 0} episodes", color = Color(0xFF9DB2CE), style = MaterialTheme.typography.labelMedium)
            }
        }

        items(season?.episodes ?: emptyList(), key = { it.id }) { episode ->
            val episodeProgress = progress[episode.id]
            Column(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF1D1D1D))
                    .combinedClickable(
                        onClick = { nav.play(episode) },
                        onLongClick = { moving = episode },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${episode.episodeNumber ?: "–"}",
                        style = MaterialTheme.typography.titleLarge,
                        color = NowPlayingOrange,
                        modifier = Modifier.width(40.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(episode.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                        Text(
                            TransferMath.bytesText(episode.sizeBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF9DB2CE),
                        )
                    }
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF3A241E)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = NowPlayingOrange)
                    }
                }
                if (episodeProgress != null && episodeProgress.durationMs > 0L) {
                    LinearProgressIndicator(
                        progress = {
                            (episodeProgress.positionMs.toFloat() / episodeProgress.durationMs).coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(3.dp).clip(CircleShape),
                        color = NowPlayingOrange,
                        trackColor = Color.White.copy(alpha = 0.15f),
                    )
                }
            }
        }

        item(key = "episode-hint") {
            Text(
                "Hold an episode to move it to another season or number.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF9DB2CE),
                modifier = Modifier.padding(20.dp),
            )
        }
    }

    moving?.let { item ->
        MoveEpisodeDialog(
            item,
            onDismiss = { moving = null },
        ) { newSeason, newEpisode ->
            scope.launch { app.repository.moveEpisode(item.id, newSeason, newEpisode) }
            moving = null
        }
    }
}

@Composable
private fun MetadataPill(label: String) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = Color(0x55CBC8C8),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = Color.White,
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun MoveEpisodeDialog(item: MediaItemEntity, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    var season by remember { mutableStateOf((item.seasonNumber ?: 1).toString()) }
    var episode by remember { mutableStateOf((item.episodeNumber ?: 1).toString()) }
    val seasonNumber = season.toIntOrNull()
    val episodeNumber = episode.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move episode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(item.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    season,
                    { season = it.filter(Char::isDigit).take(3) },
                    label = { Text("Season (0 = specials)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    episode,
                    { episode = it.filter(Char::isDigit).take(3) },
                    label = { Text("Episode") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = seasonNumber != null && episodeNumber != null && episodeNumber >= 1,
                onClick = { onConfirm(seasonNumber!!, episodeNumber!!) },
            ) { Text("Move") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
