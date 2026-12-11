package com.admoss.movora.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Loads posters from content Uris (or a frame from the video when there is none), sampled down and cached in memory. */
object PosterCache {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val frameGate = Semaphore(2)

    suspend fun load(context: Context, posterUri: String?, videoUri: String?): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = posterUri ?: videoUri ?: return@withContext null
        cache.get(key)?.let { return@withContext it.asImageBitmap() }
        val bmp = (posterUri?.let { decode(context, Uri.parse(it)) }) ?: (videoUri?.let { frame(context, Uri.parse(it)) })
        bmp?.also { cache.put(key, it) }?.asImageBitmap()
    }

    private fun decode(context: Context, uri: Uri): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_PX && bounds.outHeight / (sample * 2) >= TARGET_PX) sample *= 2
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    } catch (e: Exception) {
        null
    }

    private suspend fun frame(context: Context, uri: Uri): Bitmap? = frameGate.withPermit {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val durationMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            r.getScaledFrameAtTime((durationMs / 10) * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, TARGET_PX, TARGET_PX * 3 / 2)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private const val TARGET_PX = 480
}

private val placeholderPalette = listOf(
    listOf(Color(0xFF2B2140), Color(0xFF15101F)), listOf(Color(0xFF1F3340), Color(0xFF0F1A20)),
    listOf(Color(0xFF402A21), Color(0xFF1F130F)), listOf(Color(0xFF213D2E), Color(0xFF0F1F17)),
    listOf(Color(0xFF40213A), Color(0xFF1F0F1C)), listOf(Color(0xFF3A3A21), Color(0xFF1C1C0F)),
)

/** A poster, falling back to a frame from the video, then to a tinted placeholder with the title's initials. */
@Composable
fun PosterImage(title: String, posterUri: String?, videoUri: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, posterUri, videoUri) { value = PosterCache.load(context, posterUri, videoUri) }
    val colors = placeholderPalette[(title.hashCode() and 0x7fffffff) % placeholderPalette.size]
    Box(modifier.background(Brush.verticalGradient(colors)), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) {
            Image(b, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(title.take(2).uppercase(), style = MaterialTheme.typography.headlineMedium, color = Color.White.copy(alpha = 0.5f))
        }
    }
}

/** A portrait poster card with the title under it and an optional watch-progress bar. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    title: String,
    posterUri: String?,
    videoUri: String?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    progress: Float? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp))) {
            PosterImage(title, posterUri, videoUri, Modifier.fillMaxSize())
            if (progress != null && progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                )
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A titled horizontal row of items, hidden when empty. */
@Composable
fun <T> SectionRow(title: String, items: List<T>, itemWidth: Dp = 130.dp, content: @Composable (T) -> Unit) {
    if (items.isEmpty()) return
    Column(Modifier.padding(vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(items) { Box(Modifier.width(itemWidth)) { content(it) } }
        }
    }
}

/** A centered invitation to act, marked with an amber "projector glow" behind a play symbol. */
@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(144.dp).background(Brush.radialGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent))),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(40.dp))
            }
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { actions() }
    }
}
