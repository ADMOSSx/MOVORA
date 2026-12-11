package com.admoss.movora.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.data.entities.MediaType
import com.admoss.movora.navigation.Routes
import kotlinx.coroutines.launch

/** What can be done with one movie or episode: play, favorite, add to a collection, share. */
@Composable
fun ItemActionsDialog(app: MovoraApp, nav: NavController, item: MediaItemEntity, onChangePoster: () -> Unit = {}, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val favoriteIds by app.repository.favoriteIds().collectAsStateWithLifecycle(emptyList())
    val isFavorite = item.id in favoriteIds
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        CollectionPickerDialog(app, item, onDismiss)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(item.displayTitle()) },
        text = {
            Column {
                TextButton(onClick = { nav.play(item); onDismiss() }) { Text("Play") }
                TextButton(onClick = { scope.launch { app.repository.setFavorite(item.id, !isFavorite) }; onDismiss() }) {
                    Text(if (isFavorite) "Remove from favorites" else "Add to favorites")
                }
                TextButton(onClick = { onChangePoster() }) { Text("Change cover…") }
                TextButton(onClick = { picking = true }) { Text("Add to collection…") }
                TextButton(onClick = {
                    val route = if (item.type == MediaType.EPISODE && item.seriesId != null) Routes.shareSeries(item.seriesId!!) else Routes.shareMovie(item.id)
                    nav.navigate(route)
                    onDismiss()
                }) { Text("Share…") }
            }
        },
    )
}

@Composable
private fun CollectionPickerDialog(app: MovoraApp, item: MediaItemEntity, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val collections by app.repository.collections().collectAsStateWithLifecycle(emptyList())
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog("New collection", "Create", "", onDismiss = { creating = false }) { name ->
            scope.launch {
                val id = app.repository.createCollection(name)
                app.repository.addToCollection(id, item.id)
            }
            onDismiss()
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Add to collection") },
        text = {
            Column {
                collections.forEach { c ->
                    TextButton(onClick = { scope.launch { app.repository.addToCollection(c.id, item.id) }; onDismiss() }) { Text(c.name) }
                }
                TextButton(onClick = { creating = true }) { Text("New collection…") }
            }
        },
    )
}

/** A one-field dialog for naming or renaming something. */
@Composable
fun NameDialog(title: String, confirmLabel: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
