package com.admoss.movora.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private data class TmdbPosterCandidate(
    val title: String,
    val year: String,
    val overview: String,
    val image: Bitmap,
    val bytes: ByteArray,
)

@Composable
internal fun TmdbPosterSearchDialog(
    accessToken: String,
    initialQuery: String,
    isShow: Boolean,
    onDismiss: () -> Unit,
    onPosterSelected: (ByteArray) -> Unit,
) {
    var searchText by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<TmdbPosterCandidate>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun search() {
        val term = searchText.trim()
        if (term.isBlank() || loading) return
        scope.launch {
            loading = true
            error = null
            results = emptyList()
            try {
                results = withContext(Dispatchers.IO) {
                    val endpoint = if (isShow) "tv" else "movie"
                    val encoded = java.net.URLEncoder.encode(term, "UTF-8")
                    val connection = (URL("https://api.themoviedb.org/3/search/$endpoint?query=$encoded&include_adult=false&language=en-US&page=1").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 12000
                        readTimeout = 15000
                        requestMethod = "GET"
                        setRequestProperty("Authorization", "Bearer $accessToken")
                        setRequestProperty("accept", "application/json")
                    }
                    val json = try {
                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val body = stream.bufferedReader().use { it.readText() }
                        if (code !in 200..299) throw IllegalStateException("TMDB request failed ($code). Check the access token in Settings.")
                        JSONObject(body)
                    } finally { connection.disconnect() }
                    val array = json.optJSONArray("results") ?: org.json.JSONArray()
                    buildList {
                        for (i in 0 until minOf(array.length(), 12)) {
                            val item = array.optJSONObject(i) ?: continue
                            val path = item.optString("poster_path").takeIf { it.isNotBlank() && it != "null" } ?: continue
                            val imageConnection = (URL("https://image.tmdb.org/t/p/w342$path").openConnection() as HttpURLConnection).apply {
                                connectTimeout = 10000
                                readTimeout = 12000
                            }
                            val bytes = try { imageConnection.inputStream.use { it.readBytes() } } finally { imageConnection.disconnect() }
                            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                            val name = item.optString(if (isShow) "name" else "title").ifBlank { term }
                            val date = item.optString(if (isShow) "first_air_date" else "release_date")
                            add(TmdbPosterCandidate(name, date.take(4), item.optString("overview"), bitmap, bytes))
                        }
                    }
                }
                if (results.isEmpty()) error = "No posters found. Try another title or spelling."
            } catch (e: Exception) {
                error = e.message ?: "Could not search TMDB. Check your connection and token."
            } finally { loading = false }
        }
    }

    LaunchedEffect(initialQuery) { if (initialQuery.isNotBlank()) search() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find an official cover") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Wrong results? Change the title below and search again. You choose the exact poster before it is saved.")
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Movie or show name") },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { search() }, enabled = searchText.isNotBlank() && !loading) { Text("Search again") }
                    if (loading) CircularProgressIndicator(modifier = Modifier.padding(8.dp))
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(results) { candidate ->
                        Card(
                            onClick = { onPosterSelected(candidate.bytes) },
                            modifier = Modifier.width(132.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Column {
                                Image(
                                    candidate.image.asImageBitmap(),
                                    contentDescription = candidate.title,
                                    modifier = Modifier.fillMaxWidth().height(184.dp),
                                    contentScale = ContentScale.Crop,
                                )
                                Text(candidate.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(8.dp), maxLines = 2)
                                Text(candidate.year, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp))
                            }
                        }
                    }
                }
                Text("Poster images provided by TMDB.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Skip") } },
    )
}
