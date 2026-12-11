package com.admoss.movora.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.navigation.Routes
import com.admoss.movora.ui.components.EmptyState
import com.admoss.movora.ui.components.PosterCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LibraryScreen(app: MovoraApp, nav: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showsTab by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var actionsFor by remember { mutableStateOf<MediaItemEntity?>(null) }
    var addDialogOpen by remember { mutableStateOf(false) }
    var showNameDialogOpen by remember { mutableStateOf(false) }
    var newShowName by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var importFeedback by remember { mutableStateOf<Pair<String, String>?>(null) }
    var askPoster by remember { mutableStateOf(false) }
    var posterPromptPending by remember { mutableStateOf(false) }
    var embeddedPosterAvailable by remember { mutableStateOf(false) }
    var posterTargetTitle by remember { mutableStateOf("") }
    var posterTargetIsShow by remember { mutableStateOf(false) }
    var libraryHeaderVisible by remember { mutableStateOf(true) }
    val libraryScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && libraryHeaderVisible) {
                    libraryHeaderVisible = false
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                // Expand only when the grid can no longer consume a downward drag,
                // which means the user has reached the very top of the library.
                if (available.y > 0f && !libraryHeaderVisible) {
                    libraryHeaderVisible = true
                }
                return Offset.Zero
            }
        }
    }

    val movies by app.repository.movies().collectAsStateWithLifecycle(emptyList())
    val shows by app.repository.shows().collectAsStateWithLifecycle(emptyList())

    fun importMovie(source: Uri) {
        if (importing) return
        scope.launch {
            importing = true
            try {
                val folderText = app.settings.storageFolderUri.first()
                    ?: throw IllegalStateException("Choose your library folder in Settings before adding media.")
                val destination = Uri.parse(folderText)
                val embeddedPoster = withContext(Dispatchers.IO) { extractEmbeddedPoster(context, source) }
                val title = withContext(Dispatchers.IO) {
                    LibraryMediaImporter(context.contentResolver, destination).addMovie(source)
                }
                val embeddedPosterSaved = embeddedPoster?.let { bytes ->
                    runCatching {
                        withContext(Dispatchers.IO) { LibraryMediaImporter(context.contentResolver, destination).saveMoviePoster(title, bytes) }
                    }.isSuccess
                } ?: false
                posterTargetTitle = title
                posterTargetIsShow = false
                embeddedPosterAvailable = embeddedPosterSaved
                posterPromptPending = true
                val refreshError = runCatching { app.repository.rebuildFromFolder(destination) }.exceptionOrNull()
                importFeedback = if (refreshError == null) {
                    "Library updated" to "“$title” was moved into your movie library. The original was removed after verification."
                } else {
                    "Media moved" to "“$title” was moved into your library, but the list could not refresh. Use Rescan in Settings."
                }
            } catch (error: Exception) {
                importFeedback = "Could not add movie" to (error.message?.takeIf { it.isNotBlank() } ?: "MOVORA could not add this movie.")
            } finally {
                importing = false
            }
        }
    }

    fun importShow(sourceTree: Uri) {
        if (importing) return
        scope.launch {
            importing = true
            val readPermission = Intent.FLAG_GRANT_READ_URI_PERMISSION
            var persistedPermission = false
            try {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(sourceTree, readPermission)
                    persistedPermission = true
                }
                val folderText = app.settings.storageFolderUri.first()
                    ?: throw IllegalStateException("Choose your library folder in Settings before adding media.")
                val destination = Uri.parse(folderText)
                val importer = LibraryMediaImporter(context.contentResolver, destination)
                val sourceVideo = withContext(Dispatchers.IO) { importer.firstVideoUri(sourceTree) }
                val embeddedPoster = sourceVideo?.let { withContext(Dispatchers.IO) { extractEmbeddedPoster(context, it) } }
                val result = withContext(Dispatchers.IO) { importer.addShow(sourceTree) }
                val embeddedPosterSaved = embeddedPoster?.let { bytes ->
                    runCatching { withContext(Dispatchers.IO) { importer.saveShowPoster(result.title, bytes) } }.isSuccess
                } ?: false
                posterTargetTitle = result.title
                posterTargetIsShow = true
                embeddedPosterAvailable = embeddedPosterSaved
                posterPromptPending = true
                val refreshError = runCatching { app.repository.rebuildFromFolder(destination) }.exceptionOrNull()
                importFeedback = if (refreshError == null) {
                    "Library updated" to "Moved “${result.title}” with ${result.videoCount} video files and ${result.supportFileCount} subtitle or artwork files. Originals were removed after verification."
                } else {
                    "Media moved" to "“${result.title}” was moved, but the list could not refresh. Use Rescan in Settings."
                }
            } catch (error: Exception) {
                importFeedback = "Could not add show" to (error.message?.takeIf { it.isNotBlank() } ?: "MOVORA could not add this show.")
            } finally {
                if (persistedPermission) {
                    runCatching { context.contentResolver.releasePersistableUriPermission(sourceTree, readPermission) }
                }
                importing = false
            }
        }
    }

    val moviePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importMovie(uri)
    }
    val showPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) importShow(uri)
    }

    fun importShowFiles(showTitle: String, sources: List<Uri>) {
        if (importing) return
        scope.launch {
            importing = true
            try {
                val folderText = app.settings.storageFolderUri.first()
                    ?: throw IllegalStateException("Choose your library folder in Settings before adding media.")
                val destination = Uri.parse(folderText)
                var embeddedPoster: ByteArray? = null
                for (uri in sources) {
                    embeddedPoster = withContext(Dispatchers.IO) { extractEmbeddedPoster(context, uri) }
                    if (embeddedPoster != null) break
                }
                val importer = LibraryMediaImporter(context.contentResolver, destination)
                val result = withContext(Dispatchers.IO) { importer.addShowFiles(showTitle, sources) }
                val embeddedPosterSaved = embeddedPoster?.let { bytes ->
                    runCatching {
                        withContext(Dispatchers.IO) { importer.saveShowPoster(result.title.substringBefore(" (originals kept:"), bytes) }
                    }.isSuccess
                } ?: false
                posterTargetTitle = result.title
                posterTargetIsShow = true
                embeddedPosterAvailable = embeddedPosterSaved
                posterPromptPending = true
                val refreshError = runCatching { app.repository.rebuildFromFolder(destination) }.exceptionOrNull()
                val hasOriginals = result.title.contains("(originals kept:")
                importFeedback = when {
                    refreshError != null -> "Show added" to "“${result.title}” was added, but the library could not refresh. Use Rescan in Settings."
                    hasOriginals -> "Show added — originals remain" to "MOVORA verified and added ${result.videoCount} episode videos, but Android did not allow deleting every original. The selected originals may still take space."
                    else -> "Library updated" to "Created “${result.title}” and moved ${result.videoCount} episode videos plus ${result.supportFileCount} subtitle or artwork files."
                }
            } catch (error: Exception) {
                importFeedback = "Could not add show" to (error.message?.takeIf { it.isNotBlank() } ?: "MOVORA could not add this show.")
            } finally {
                importing = false
            }
        }
    }

    val showFilesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importShowFiles(newShowName, uris)
    }

    val posterImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val folderText = app.settings.storageFolderUri.first()
                        ?: throw IllegalStateException("Choose your library folder in Settings.")
                    val destination = Uri.parse(folderText)
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("Could not read the selected image.")
                    }
                    withContext(Dispatchers.IO) {
                        val importer = LibraryMediaImporter(context.contentResolver, destination)
                        if (posterTargetIsShow) importer.saveShowPoster(posterTargetTitle.substringBefore(" (originals kept:"), bytes)
                        else importer.saveMoviePoster(posterTargetTitle, bytes)
                    }
                    app.repository.rebuildFromFolder(destination)
                    importFeedback = "Cover saved" to "Your selected image is saved in the MOVORA library and available offline."
                } catch (error: Exception) {
                    importFeedback = "Could not save cover" to (error.message ?: "MOVORA could not save this image.")
                }
            }
        }
    }

    val movieCount = movies.size
    val showCount = shows.size
    val totalCount = movieCount + showCount
    val normalizedQuery = query.trim()

    Column(Modifier.fillMaxSize().statusBarsPadding().nestedScroll(libraryScrollConnection)) {
        AnimatedVisibility(
            visible = libraryHeaderVisible,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "YOUR COLLECTION",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        letterSpacing = 1.4.sp,
                    )
                    Text(
                        "Library",
                        style = MaterialTheme.typography.headlineLarge,
                        maxLines = 1,
                    )
                    Text(
                        "$movieCount movies · $showCount shows · $totalCount items",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = { addDialogOpen = true },
                    enabled = !importing,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (importing) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(if (importing) "Adding…" else "Add media")
                }
            }
    
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp,
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("YOUR MEDIA, IN ONE PLACE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Pick up where you left off.", style = MaterialTheme.typography.titleMedium)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(totalCount.toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        Text("items", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
    
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search movies and shows") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            )
    
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilterChip(
                    selected = !showsTab,
                    onClick = { showsTab = false },
                    label = { Text("Movies  $movieCount", fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                )
                FilterChip(
                    selected = showsTab,
                    onClick = { showsTab = true },
                    label = { Text("Shows  $showCount", fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                )
            }
    
    
            }
        }

        if (!showsTab) {
            val list = movies.filter { it.title.contains(normalizedQuery, ignoreCase = true) }
            if (list.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    EmptyState(
                        if (normalizedQuery.isEmpty()) "No movies yet" else "No matching movies",
                        if (normalizedQuery.isEmpty()) "Add a movie from your device to start your collection."
                        else "Try another title or clear your search.",
                    ) {
                        Button(onClick = { addDialogOpen = true }, enabled = !importing) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Add movie")
                        }
                    }
                }
            } else {
                Text(
                    if (normalizedQuery.isEmpty()) "YOUR MOVIES" else "${list.size} RESULTS",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 17.dp, bottom = 2.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.1.sp,
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(132.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(list, key = { it.id }) { movie ->
                        PosterCard(
                            movie.title,
                            movie.posterUri,
                            movie.documentUri,
                            onClick = { nav.navigate(Routes.movie(movie.id)) },
                            onLongClick = { actionsFor = movie },
                        )
                    }
                }
            }
        } else {
            val list = shows.filter { it.series.title.contains(normalizedQuery, ignoreCase = true) }
            if (list.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    EmptyState(
                        if (normalizedQuery.isEmpty()) "No shows yet" else "No matching shows",
                        if (normalizedQuery.isEmpty()) "Add a show folder with its seasons and episodes."
                        else "Try another title or clear your search.",
                    ) {
                        Button(onClick = { addDialogOpen = true }, enabled = !importing) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Add show")
                        }
                    }
                }
            } else {
                Text(
                    if (normalizedQuery.isEmpty()) "YOUR SHOWS" else "${list.size} RESULTS",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 17.dp, bottom = 2.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.1.sp,
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(132.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(list, key = { it.series.id }) { show ->
                        val first = show.seasons.firstOrNull()?.episodes?.firstOrNull()
                        val episodes = show.seasons.sumOf { it.episodes.size }
                        PosterCard(
                            show.series.title,
                            show.series.posterUri,
                            first?.documentUri,
                            subtitle = "${show.seasons.size} season${if (show.seasons.size == 1) "" else "s"} · $episodes episodes",
                            onClick = { nav.navigate(Routes.series(show.series.id)) },
                            onLongClick = {
                                posterTargetTitle = show.series.title
                                posterTargetIsShow = true
                                embeddedPosterAvailable = false
                                askPoster = true
                            },
                        )
                    }
                }
            }
        }
    }

    if (addDialogOpen) {
        AlertDialog(
            onDismissRequest = { addDialogOpen = false },
            title = { Text("Add to MOVORA") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Choose what you want to add to your library.")
                    Button(
                        onClick = {
                            addDialogOpen = false
                            moviePicker.launch(arrayOf("video/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add a movie")
                    }
                    OutlinedButton(
                        onClick = {
                            addDialogOpen = false
                            newShowName = ""
                            showNameDialogOpen = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Create a show")
                    }
                    Text(
                        "Enter a show name and select multiple episode videos. You can also include subtitle and artwork files. The existing folder-import option remains available below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            addDialogOpen = false
                            showPicker.launch(null)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Import an existing show folder instead") }
                }
            },
            confirmButton = {
                TextButton(onClick = { addDialogOpen = false }) { Text("Close") }
            },
        )
    }

    if (showNameDialogOpen) {
        AlertDialog(
            onDismissRequest = { showNameDialogOpen = false },
            title = { Text("Create a show") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Enter the show name, then select its episode videos and any subtitle or artwork files.")
                    OutlinedTextField(
                        value = newShowName,
                        onValueChange = { newShowName = it },
                        singleLine = true,
                        label = { Text("Show name") },
                        placeholder = { Text("e.g. Breaking Bad") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newShowName.isNotBlank() && !importing,
                    onClick = {
                        showNameDialogOpen = false
                        showFilesPicker.launch(arrayOf("video/*", "text/*", "image/*"))
                    },
                ) { Text("Choose files") }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialogOpen = false }) { Text("Cancel") }
            },
        )
    }


    if (askPoster) {
        AlertDialog(
            onDismissRequest = { askPoster = false },
            title = { Text("Find the official cover?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (embeddedPosterAvailable) {
                            "MOVORA saved artwork from the video. Would you like to search for the official ${if (posterTargetIsShow) "TV series" else "movie"} poster and replace it? The image you choose will be saved offline."
                        } else {
                            "Would you like to search for the official ${if (posterTargetIsShow) "TV series" else "movie"} poster? Download the image you like, then return here and choose it. The cover will be saved offline."
                        },
                    )
                    Button(
                        onClick = {
                            val kind = if (posterTargetIsShow) "TV series poster" else "official movie poster"
                            val searchUrl = "https://www.google.com/search?tbm=isch&q=" + Uri.encode("\"${cleanPosterSearchTitle(posterTargetTitle)}\" $kind")
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Search Google Images") }
                    OutlinedButton(
                        onClick = {
                            val kind = if (posterTargetIsShow) "TV show poster" else "movie poster"
                            val searchUrl = "https://www.bing.com/images/search?q=" + Uri.encode("\"${cleanPosterSearchTitle(posterTargetTitle)}\" $kind")
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Search Bing Images") }
                    Button(onClick = { askPoster = false; posterImagePicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Choose downloaded cover") }
                    Text("Download the poster in your browser first, then return and choose it from Downloads.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { askPoster = false; posterPromptPending = false }) { Text("Not now") } },
        )
    }

    importFeedback?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { importFeedback = null },
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { importFeedback = null; if (posterPromptPending) { posterPromptPending = false; askPoster = true } }) { Text("Done") } },
        )
    }

    actionsFor?.let { item ->
        ItemActionsDialog(app, nav, item, onChangePoster = { posterTargetTitle = item.title; posterTargetIsShow = false; embeddedPosterAvailable = false; actionsFor = null; askPoster = true }, onDismiss = { actionsFor = null })
    }
}

/** Removes common release-file tags so image searches use the actual movie/show title. */
private fun cleanPosterSearchTitle(rawTitle: String): String {
    val normalized = rawTitle.substringBefore(" (originals kept:")
        .replace(Regex("[._]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (normalized.isEmpty()) return normalized

    val releaseTag = Regex(
        "(?i)\\b(?:2160p|1080p|720p|480p|4k|8k|blu[ -]?ray|brrip|bdrip|webrip|web[ -]?dl|hdtv|dvdrip|x264|x265|h264|h265|hevc|av1|aac|dts|hdr10|hdr|proper|repack|remux|extended|unrated|yify|yts)\\b",
    ).find(normalized)
    return normalized.substring(0, releaseTag?.range?.first ?: normalized.length).trim().ifEmpty { normalized }
}
