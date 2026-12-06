package com.admoss.movora.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.manifest.FileRole
import com.admoss.movora.core.manifest.ManifestPlanner
import com.admoss.movora.core.manifest.ShareEpisode
import com.admoss.movora.core.manifest.ShareFile
import com.admoss.movora.core.manifest.ShareMovie
import com.admoss.movora.core.manifest.ShareScope
import com.admoss.movora.core.manifest.ShareSelection
import com.admoss.movora.core.manifest.ShareSeries
import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.transfer.TransferMath
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.data.entities.MediaType
import com.admoss.movora.data.entities.SeriesEntity
import com.admoss.movora.navigation.Routes
import com.admoss.movora.sharing.FileHasher
import com.admoss.movora.sharing.HashCacheStore
import com.admoss.movora.sharing.Permissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class ShareKind { SERIES, MOVIE, COLLECTION }

private class ShareData(val title: String, val series: SeriesEntity?, val items: List<MediaItemEntity>)

private sealed interface Prep {
    object Idle : Prep
    class Hashing(val doneBytes: Long, val totalBytes: Long, val label: String) : Prep
    class Failed(val message: String) : Prep
}

/** Choose what to send (whole series, one season, selected episodes, a movie or a collection) and start sharing. */
@Composable
fun ShareScreen(app: MovoraApp, nav: NavController, kind: ShareKind, id: Long) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by produceState<ShareData?>(null, kind, id) { value = loadShareData(app, kind, id) }
    var mode by remember { mutableStateOf(0) } // 0 entire, 1 one season, 2 selected episodes
    var season by remember { mutableStateOf(1) }
    var picked by remember { mutableStateOf(setOf<Long>()) }
    var prep by remember { mutableStateOf<Prep>(Prep.Idle) }

    val d = data
    if (d == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { Text("Loading…") }
        return
    }
    val bySeason = d.items.filter { it.type == MediaType.EPISODE }.groupBy { it.seasonNumber ?: 0 }.toSortedMap()
    val chosen: List<MediaItemEntity> = when {
        kind != ShareKind.SERIES -> d.items
        mode == 0 -> d.items
        mode == 1 -> bySeason[season] ?: emptyList()
        else -> d.items.filter { it.id in picked }
    }
    val chosenBytes = chosen.sumOf { it.sizeBytes }

    fun start() {
        scope.launch {
            try {
                val chunk = app.settings.chunkSizeBytes.first()
                val hasher = FileHasher(context, HashCacheStore(app.database))
                var done = 0L
                prep = Prep.Hashing(0, chosenBytes, "Preparing…")
                val planned = buildPlan(app, hasher, d, chosen, chunk) { bytes, label -> done += bytes; prep = Prep.Hashing(done, chosenBytes, label) }
                if (planned.manifest.files.isEmpty()) {
                    prep = Prep.Failed("Nothing is selected.")
                    return@launch
                }
                val sources = planned.sourceKeyByFileId.mapValues { Uri.parse(it.value) }
                if (app.coordinator.startSend(planned.manifest, sources, d.title)) {
                    prep = Prep.Idle
                    nav.navigate(Routes.SEND)
                } else {
                    prep = Prep.Failed("Another transfer is already running.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                prep = Prep.Failed(e.message ?: "Could not prepare the files.")
            }
        }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Permissions.blocking(context, Role.SENDER).isEmpty()) start() else prep = Prep.Failed("MOVORA needs the nearby-devices permission to start sharing.")
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("Share ${d.title}", style = MaterialTheme.typography.titleLarge, maxLines = 1)
        }
        if (kind == ShareKind.SERIES) {
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(mode == 0, { mode = 0 }, { Text("Entire series") })
                FilterChip(mode == 1, { mode = 1 }, { Text("One season") })
                FilterChip(mode == 2, { mode = 2 }, { Text("Selected episodes") })
            }
            if (mode == 1) LazyRow(Modifier.padding(top = 10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(bySeason.keys.toList()) { n -> FilterChip(season == n, { season = n }, { Text(if (n == 0) "Specials" else "Season $n") }) }
            }
            if (mode == 2) LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                bySeason.forEach { (n, eps) ->
                    item { Text(if (n == 0) "Specials" else "Season $n", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
                    items(eps, key = { it.id }) { e ->
                        Row(Modifier.fillMaxWidth().clickable { picked = if (e.id in picked) picked - e.id else picked + e.id }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = e.id in picked, onCheckedChange = { picked = if (it) picked + e.id else picked - e.id })
                            Text("E${e.episodeNumber} · ${e.title}  (${TransferMath.bytesText(e.sizeBytes)})", maxLines = 1)
                        }
                    }
                }
            } else androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                items(d.items, key = { it.id }) { Text("${it.displayTitle()}  (${TransferMath.bytesText(it.sizeBytes)})", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), maxLines = 1) }
            }
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${chosen.size} item${if (chosen.size == 1) "" else "s"} · ${TransferMath.bytesText(chosenBytes)}", style = MaterialTheme.typography.titleMedium)
            when (val p = prep) {
                is Prep.Hashing -> {
                    LinearProgressIndicator(progress = { TransferMath.fraction(p.doneBytes, p.totalBytes) }, modifier = Modifier.fillMaxWidth())
                    Text("${p.label} ${TransferMath.bytesText(p.doneBytes)} of ${TransferMath.bytesText(p.totalBytes)}", style = MaterialTheme.typography.bodyMedium)
                }
                is Prep.Failed -> Text(p.message, color = MaterialTheme.colorScheme.error)
                Prep.Idle -> Text("Files are sent exactly as they are: no compression, no quality loss.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(
                enabled = chosen.isNotEmpty() && prep !is Prep.Hashing,
                onClick = {
                    val missing = Permissions.missing(context, Role.SENDER).map { it.permission }
                    if (Permissions.blocking(context, Role.SENDER).isEmpty()) start() else permissions.launch(missing.toTypedArray())
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Share") }
        }
    }
}

private suspend fun loadShareData(app: MovoraApp, kind: ShareKind, id: Long): ShareData? = when (kind) {
    ShareKind.SERIES -> app.database.seriesDao().byId(id)?.let { ShareData(it.title, it, app.repository.episodesOfSeries(id)) }
    ShareKind.MOVIE -> app.repository.item(id)?.let { ShareData(it.title, null, listOf(it)) }
    ShareKind.COLLECTION -> {
        val name = app.repository.collections().first().firstOrNull { it.id == id }?.name ?: "Collection"
        ShareData(name, null, app.repository.collectionItems(id).first())
    }
}

/** Hashes every file involved and turns the chosen items into a manifest; episodes stay grouped under their series. */
private suspend fun buildPlan(
    app: MovoraApp, hasher: FileHasher, d: ShareData, chosen: List<MediaItemEntity>, chunk: Long, progress: (Long, String) -> Unit,
): com.admoss.movora.core.manifest.PlannedShare {
    suspend fun file(uri: String, name: String, role: FileRole, label: String): ShareFile {
        val h = hasher.hash(Uri.parse(uri), chunk) { progress(it, label) }
        return ShareFile(uri, name, h.identity.sizeBytes, h.fileSha256, role)
    }
    suspend fun subtitles(item: MediaItemEntity) = app.repository.subtitlesOf(item.id).map { t -> file(t.uri, hasher.displayName(Uri.parse(t.uri)), FileRole.SUBTITLE, item.title) }

    val series = ArrayList<ShareSeries>()
    val movies = ArrayList<ShareMovie>()
    val bySeries = chosen.filter { it.type == MediaType.EPISODE && it.seriesId != null }.groupBy { it.seriesId!! }
    for ((sid, eps) in bySeries) {
        val entity = d.series?.takeIf { it.id == sid } ?: app.database.seriesDao().byId(sid) ?: continue
        val poster = entity.posterUri?.let { file(it, hasher.displayName(Uri.parse(it)), FileRole.POSTER, entity.title) }
        val episodes = eps.filter { it.seasonNumber != null && it.episodeNumber != null }.map { e ->
            ShareEpisode(e.seasonNumber!!, e.episodeNumber!!, e.title, file(e.documentUri, e.relativePath.substringAfterLast('/'), FileRole.VIDEO, e.displayTitle()), subtitles(e))
        }
        series += ShareSelection.select(ShareSeries(entity.title, entity.overview, poster, episodes), ShareScope.Entire)
    }
    for (m in chosen.filter { it.type == MediaType.MOVIE }) {
        val poster = m.posterUri?.let { file(it, hasher.displayName(Uri.parse(it)), FileRole.POSTER, m.title) }
        movies += ShareMovie(m.title, file(m.documentUri, m.relativePath.substringAfterLast('/'), FileRole.VIDEO, m.title), poster, subtitles(m))
    }
    return ManifestPlanner.plan(series, movies)
}
