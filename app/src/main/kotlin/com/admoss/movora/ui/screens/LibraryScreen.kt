package com.admoss.movora.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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

    val movieCount = movies.size
    val showCount = shows.size
    val totalCount = movieCount + showCount
    val normalizedQuery = query.trim()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "YOUR COLLECTION",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        "$totalCount ITEMS",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            Text("Library", style = MaterialTheme.typography.headlineLarge)
            Text(
                "$movieCount movies · $showCount shows",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        )

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilterChip(
                selected = !showsTab,
                onClick = { showsTab = false },
                label = { Text("Movies  $movieCount") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = showsTab,
                onClick = { showsTab = true },
                label = { Text("Shows  $showCount") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.weight(1f),
            )
        }

        if (!showsTab) {
            val list = movies.filter { it.title.contains(normalizedQuery, ignoreCase = true) }
            if (list.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    EmptyState(
                        if (normalizedQuery.isEmpty()) "No movies yet" else "No matching movies",
                        if (normalizedQuery.isEmpty()) {
                            "Movies in your library folder will appear here."
                        } else {
                            "Try another title or clear your search."
                        },
                    )
                }
            } else {
                Text(
                    if (normalizedQuery.isEmpty()) "YOUR MOVIES" else "${list.size} RESULTS",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            onClick = { nav.play(movie) },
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
                        if (normalizedQuery.isEmpty()) {
                            "Series are grouped automatically from season and episode names."
                        } else {
                            "Try another title or clear your search."
                        },
                    )
                }
            } else {
                Text(
                    if (normalizedQuery.isEmpty()) "YOUR SHOWS" else "${list.size} RESULTS",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        )
                    }
                }
            }
        }
    }

    actionsFor?.let { item ->
        ItemActionsDialog(app, nav, item) { actionsFor = null }
    }
}
