package com.admoss.movora.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.data.entities.CollectionEntity
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.navigation.Routes
import com.admoss.movora.ui.components.EmptyState
import com.admoss.movora.ui.components.PosterCard
import kotlinx.coroutines.launch

@Composable
fun CollectionsScreen(app: MovoraApp, nav: NavController) {
    val scope = rememberCoroutineScope()
    val collections by app.repository.collections().collectAsStateWithLifecycle(emptyList())
    val favorites by app.repository.favorites().collectAsStateWithLifecycle(emptyList())
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<CollectionEntity?>(null) }
    var deleting by remember { mutableStateOf<CollectionEntity?>(null) }
    var actionsFor by remember { mutableStateOf<MediaItemEntity?>(null) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("YOUR SAVED MEDIA", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, letterSpacing = 1.2.sp)
                Text("Favorite", style = MaterialTheme.typography.headlineMedium)
            }
            Button(onClick = { creating = true }) { Text("New list") }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("MY LIST", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, letterSpacing = 1.2.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${favorites.size} saved", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (favorites.isEmpty()) {
                item {
                    Text(
                        "Your favorites will appear here. Tap the heart on a movie or show to save it.",
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(favorites, key = { it.id }) { media ->
                            PosterCard(
                                media.displayTitle(),
                                media.posterUri,
                                media.documentUri,
                                modifier = Modifier.width(116.dp),
                                onClick = { nav.openMedia(media) },
                                onLongClick = { actionsFor = media },
                            )
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("COLLECTIONS", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, letterSpacing = 1.2.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${collections.size} lists", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (collections.isEmpty()) {
                item {
                    Text(
                        "Create a collection to group movies and episodes, then share the whole list.",
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                items(collections, key = { it.id }) { collection ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { nav.navigate(Routes.collection(collection.id)) }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(collection.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { renaming = collection }) { Icon(Icons.Filled.Edit, contentDescription = "Rename") }
                        IconButton(onClick = { deleting = collection }) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    if (creating) {
        NameDialog("New collection", "Create", "", { creating = false }) { name ->
            scope.launch { app.repository.createCollection(name) }
            creating = false
        }
    }
    renaming?.let { collection ->
        NameDialog("Rename collection", "Save", collection.name, { renaming = null }) { name ->
            scope.launch { app.repository.renameCollection(collection.id, name) }
            renaming = null
        }
    }
    deleting?.let { collection ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${collection.name}\"?") },
            text = { Text("The movies and episodes stay in your library; only the collection is removed.") },
            confirmButton = {
                TextButton(onClick = { scope.launch { app.repository.deleteCollection(collection.id) }; deleting = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    actionsFor?.let { media ->
        ItemActionsDialog(app, nav, media, onDismiss = { actionsFor = null })
    }
}

@Composable
fun CollectionDetailScreen(app: MovoraApp, nav: NavController, collectionId: Long) {
    val scope = rememberCoroutineScope()
    val collections by app.repository.collections().collectAsStateWithLifecycle(emptyList())
    val items by app.repository.collectionItems(collectionId).collectAsStateWithLifecycle(emptyList())
    var removing by remember { mutableStateOf<MediaItemEntity?>(null) }
    val name = collections.firstOrNull { it.id == collectionId }?.name ?: "Collection"

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1)
            IconButton(enabled = items.isNotEmpty(), onClick = { nav.navigate(Routes.shareCollection(collectionId)) }) { Icon(Icons.Filled.Share, contentDescription = "Share collection") }
        }
        if (items.isEmpty()) {
            EmptyState("Empty collection", "Hold a movie or episode anywhere in the library and choose \"Add to collection\".")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(120.dp), contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(items, key = { it.id }) { m ->
                    PosterCard(m.displayTitle(), m.posterUri, m.documentUri, onClick = { nav.play(m) }, onLongClick = { removing = m })
                }
            }
        }
    }
    removing?.let { m ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove from collection?") },
            text = { Text(m.displayTitle()) },
            confirmButton = { TextButton(onClick = { scope.launch { app.repository.removeFromCollection(collectionId, m.id) }; removing = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}
