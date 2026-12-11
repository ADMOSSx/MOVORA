package com.admoss.movora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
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
import com.admoss.movora.ui.components.PosterImage
import kotlinx.coroutines.launch

private val DiscoverOrange = Color(0xFFFF3D00)
private val DiscoverMuted = Color(0xFFCBC8C8)
private val DiscoverSeeAll = Color(0xFFF8A245)

fun MediaItemEntity.displayTitle(): String =
    if (type == MediaType.EPISODE && seasonNumber != null && episodeNumber != null) "S$seasonNumber E$episodeNumber · $title" else title

/** Opens a movie detail page, a series page, or the player for a loose episode. */
fun NavController.play(item: MediaItemEntity) = navigate(Routes.player(item.id))

fun NavController.openMedia(item: MediaItemEntity) {
    if (item.type == MediaType.MOVIE) navigate(Routes.movie(item.id)) else play(item)
}

private data class DiscoverCard(
    val key: String,
    val title: String,
    val posterUri: String?,
    val videoUri: String?,
    val item: MediaItemEntity?,
    val seriesId: Long? = null,
)

@Composable
fun HomeScreen(app: MovoraApp, nav: NavController) {
    val repo = app.repository
    val continueWatching by repo.continueWatching().collectAsStateWithLifecycle(emptyList())
    val favorites by repo.favorites().collectAsStateWithLifecycle(emptyList())
    val recent by repo.recentlyAdded(20).collectAsStateWithLifecycle(emptyList())
    val movies by repo.movies().collectAsStateWithLifecycle(emptyList())
    val shows by repo.shows().collectAsStateWithLifecycle(emptyList())
    var progress by remember { mutableStateOf<Map<Long, Float>>(emptyMap()) }
    var activeCategory by remember { mutableStateOf("Recently added") }
    var filterDialog by remember { mutableStateOf(false) }

    LaunchedEffect(continueWatching) {
        progress = continueWatching.associate { item ->
            val p = repo.progressOf(item.id)
            item.id to (if (p != null && p.durationMs > 0) (p.positionMs.toFloat() / p.durationMs).coerceIn(0f, 1f) else 0f)
        }
    }

    val movieCards = remember(movies) {
        movies.map { item -> DiscoverCard("movie-${item.id}", item.title, item.posterUri, item.documentUri, item) }
    }
    val showCards = remember(shows) {
        shows.mapNotNull { show ->
            val firstEpisode = show.seasons.firstOrNull()?.episodes?.firstOrNull() ?: return@mapNotNull null
            DiscoverCard(
                key = "series-${show.series.id}",
                title = show.series.title,
                posterUri = show.series.posterUri ?: firstEpisode.posterUri,
                videoUri = firstEpisode.documentUri,
                item = firstEpisode,
                seriesId = show.series.id,
            )
        }
    }
    val recentCards = remember(recent) {
        recent.map { item -> DiscoverCard("recent-${item.id}", item.displayTitle(), item.posterUri, item.documentUri, item) }
    }
    val favoriteCards = remember(favorites) {
        favorites.map { item -> DiscoverCard("favorite-${item.id}", item.displayTitle(), item.posterUri, item.documentUri, item) }
    }
    val carouselCards = when (activeCategory) {
        "Movies" -> movieCards
        "TV Shows" -> showCards
        "My list" -> favoriteCards
        else -> recentCards
    }.ifEmpty { (recentCards + favoriteCards + movieCards + showCards).distinctBy { it.key }.take(12) }

    val lastWatched = continueWatching.ifEmpty { recent }
    val lastWatchedTitle = if (continueWatching.isEmpty()) "Recently added" else "Last watched"

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .background(Color(0xFF131313)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 18.dp, top = 22.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Discover",
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold),
                color = DiscoverOrange,
            )
            IconButton(onClick = { nav.navigate(Routes.LIBRARY) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.ArrowForward, contentDescription = "Open library", tint = DiscoverOrange)
            }
            Spacer(Modifier.weight(1f))
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(19.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("Movies", "TV Shows", "Recently added", "My list").forEach { category ->
                Text(
                    category,
                    modifier = Modifier.clickable { activeCategory = category }.padding(vertical = 8.dp),
                    color = if (activeCategory == category) DiscoverOrange else DiscoverMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Text(
                "Filter",
                modifier = Modifier.clickable { filterDialog = true }.padding(vertical = 8.dp),
                color = DiscoverMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (carouselCards.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
                EmptyState(
                    "Your library is waiting",
                    "Add movies or shows to see their posters here.",
                    Modifier.fillMaxSize(),
                ) {
                    TextButton(onClick = { nav.navigate(Routes.LIBRARY) }) { Text("Add media", color = DiscoverOrange) }
                }
            }
        } else {
            val pagerState = rememberPagerState(pageCount = { carouselCards.size })
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val inset = ((maxWidth - 150.dp) / 2).coerceAtLeast(0.dp)
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth().height(252.dp),
                    pageSize = PageSize.Fixed(150.dp),
                    contentPadding = PaddingValues(horizontal = inset),
                    pageSpacing = 16.dp,
                ) { page ->
                    val card = carouselCards[page]
                    val selected = pagerState.currentPage == page
                    val cardWidth = if (selected) 150.dp else 132.dp
                    val cardHeight = if (selected) 200.dp else 154.dp
                    Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .padding(top = if (selected) 0.dp else 22.dp)
                                .width(cardWidth)
                                .height(cardHeight)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    card.seriesId?.let { nav.navigate(Routes.series(it)) }
                                        ?: card.item?.let { item -> nav.openMedia(item) }
                                },
                        ) {
                            PosterImage(card.title, card.posterUri, card.videoUri, Modifier.fillMaxSize())
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f))),
                                ),
                            )
                        }
                        Text(
                            card.title,
                            modifier = Modifier.padding(top = 10.dp),
                            color = DiscoverMuted,
                            fontSize = if (selected) 14.sp else 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(carouselCards.size.coerceAtMost(7)) { index ->
                    val active = index == (pagerState.currentPage.coerceAtMost(6))
                    Box(
                        Modifier
                            .padding(horizontal = 2.dp)
                            .width(if (active) 20.dp else 7.dp)
                            .height(7.dp)
                            .clip(CircleShape)
                            .background(if (active) DiscoverOrange else Color(0xFF9F9F9F)),
                    )
                }
            }
        }

        DiscoverPosterSection(
            title = lastWatchedTitle,
            items = lastWatched,
            progress = progress,
            onSeeAll = { nav.navigate(Routes.LIBRARY) },
            onOpen = { nav.openMedia(it) },
        )
        DiscoverPosterSection(
            title = "My list",
            items = favorites,
            progress = emptyMap(),
            onSeeAll = { nav.navigate(Routes.COLLECTIONS) },
            onOpen = { nav.openMedia(it) },
        )

        if (lastWatched.isEmpty() && favorites.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) {
                Text("Your next favorite starts here.", color = DiscoverMuted, fontSize = 13.sp)
            }
        }
    }

    if (filterDialog) {
        AlertDialog(
            onDismissRequest = { filterDialog = false },
            title = { Text("Filter your library") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Movies", "TV Shows", "Recently added", "My list").forEach { category ->
                        TextButton(onClick = { activeCategory = category; filterDialog = false }) {
                            Text(category, color = if (activeCategory == category) DiscoverOrange else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { filterDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun DiscoverPosterSection(
    title: String,
    items: List<MediaItemEntity>,
    progress: Map<Long, Float>,
    onSeeAll: () -> Unit,
    onOpen: (MediaItemEntity) -> Unit,
) {
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = Color(0xFFFF2E00), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(
                "See all",
                modifier = Modifier.clickable(onClick = onSeeAll),
                color = DiscoverSeeAll,
                fontSize = 13.sp,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            items(items, key = { it.id }) { item ->
                Box(
                    Modifier
                        .width(117.dp)
                        .height(171.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpen(item) },
                ) {
                    PosterImage(item.displayTitle(), item.posterUri, item.documentUri, Modifier.fillMaxSize())
                    progress[item.id]?.takeIf { it > 0f }?.let { value ->
                        LinearProgressIndicator(
                            progress = { value.coerceIn(0f, 1f) },
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                            trackColor = Color.White.copy(alpha = 0.24f),
                        )
                    }
                }
            }
        }
    }
}
