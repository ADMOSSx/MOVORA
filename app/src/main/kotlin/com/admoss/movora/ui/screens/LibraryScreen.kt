package com.admoss.movora.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.FilterChip
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.navigation.Routes
import com.admoss.movora.ui.components.EmptyState
import com.admoss.movora.ui.components.PosterCard

@Composable
fun LibraryScreen(app: MovoraApp, nav: NavController) {
    var showsTab by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var actionsFor by remember { mutableStateOf<MediaItemEntity?>(null) }
    val movies by app.repository.movies().collectAsStateWithLifecycle(emptyList())
    val shows by app.repository.shows().collectAsStateWithLifecycle(emptyList())

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("Library", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
        Text("${movies.size} movies · ${shows.size} shows", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true, placeholder = { Text("Search your library") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedBorderColor = Color.Transparent, focusedBorderColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        )
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(selected = !showsTab, onClick = { showsTab = false }, label = { Text("Movies (${movies.size})") })
            FilterChip(selected = showsTab, onClick = { showsTab = true }, label = { Text("Shows (${shows.size})") })
        }
        val q = query.trim()
        if (!showsTab) {
            val list = movies.filter { it.title.contains(q, ignoreCase = true) }
            if (list.isEmpty()) EmptyState("No movies", if (q.isEmpty()) "Movies in your library folder appear here." else "Nothing matches \"$q\".")
            else LazyVerticalGrid(
                columns = GridCells.Adaptive(120.dp), contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(list, key = { it.id }) { m ->
                    PosterCard(m.title, m.posterUri, m.documentUri, onClick = { nav.play(m) }, onLongClick = { actionsFor = m })
                }
            }
        } else {
            val list = shows.filter { it.series.title.contains(q, ignoreCase = true) }
            if (list.isEmpty()) EmptyState("No shows", if (q.isEmpty()) "Series are grouped automatically from season and episode names." else "Nothing matches \"$q\".")
            else LazyVerticalGrid(
                columns = GridCells.Adaptive(120.dp), contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(list, key = { it.series.id }) { s ->
                    val first = s.seasons.firstOrNull()?.episodes?.firstOrNull()
                    val episodes = s.seasons.sumOf { it.episodes.size }
                    PosterCard(
                        s.series.title, s.series.posterUri, first?.documentUri,
                        subtitle = "${s.seasons.size} season${if (s.seasons.size == 1) "" else "s"} · $episodes episodes",
                        onClick = { nav.navigate(Routes.series(s.series.id)) },
                    )
                }
            }
        }
    }
    actionsFor?.let { ItemActionsDialog(app, nav, it) { actionsFor = null } }
}
