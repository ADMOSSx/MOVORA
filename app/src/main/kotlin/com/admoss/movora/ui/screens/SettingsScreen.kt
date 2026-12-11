package com.admoss.movora.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.storage.StorageMode
import com.admoss.movora.core.transfer.TransferSettings
import com.admoss.movora.data.ThemeMode
import com.admoss.movora.navigation.Routes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(app: MovoraApp, nav: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = app.settings
    val theme by settings.theme.collectAsStateWithLifecycle(ThemeMode.DARK)
    val folder by settings.storageFolderUri.collectAsStateWithLifecycle(null)
    val mode by settings.storageMode.collectAsStateWithLifecycle(null)
    val streams by settings.streamCount.collectAsStateWithLifecycle(TransferSettings.DEFAULT_STREAMS)
    val chunk by settings.chunkSizeBytes.collectAsStateWithLifecycle(TransferSettings.DEFAULT_CHUNK_BYTES)
    var streamSlider by remember(streams) { mutableFloatStateOf(streams.toFloat()) }
    var scanning by remember { mutableStateOf(false) }

    Column(Modifier.statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp))

        Section("Appearance") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeMode.values().forEach { m ->
                    FilterChip(selected = theme == m, onClick = { scope.launch { settings.setTheme(m) } }, label = { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) })
                }
            }
        }

        Section("Library folder") {
            Text(folder?.let { Uri.decode(it).substringAfterLast("tree/") } ?: "Not chosen yet", style = MaterialTheme.typography.bodyMedium)
            Text(
                when (mode?.let { runCatching { StorageMode.valueOf(it) }.getOrNull() }) {
                    StorageMode.DIRECT -> "Fast mode: files are written straight into the folder."
                    StorageMode.STAGED -> "Compatible mode: files are copied in after they arrive (one extra step)."
                    else -> "Mode is decided when you choose a folder."
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { nav.navigate(Routes.ONBOARDING) }) { Text("Change folder") }
                OutlinedButton(enabled = !scanning && folder != null, onClick = {
                    scope.launch {
                        scanning = true
                        runCatching { settings.storageFolderUri.first()?.let { app.repository.rebuildFromFolder(Uri.parse(it)) } }
                        scanning = false
                    }
                }) { Text(if (scanning) "Scanning…" else "Rescan") }
            }
        }

        Section("Sharing") {
            Text("Parallel streams: ${streamSlider.roundToInt()}", style = MaterialTheme.typography.titleMedium)
            Slider(
                value = streamSlider, onValueChange = { streamSlider = it },
                onValueChangeFinished = { scope.launch { settings.setStreamCount(streamSlider.roundToInt()) } },
                valueRange = TransferSettings.MIN_STREAMS.toFloat()..TransferSettings.MAX_STREAMS.toFloat(),
                steps = TransferSettings.MAX_STREAMS - TransferSettings.MIN_STREAMS - 1,
            )
            Text("Chunk size", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TransferSettings.ALLOWED_CHUNK_BYTES.forEach { bytes ->
                    FilterChip(selected = chunk == bytes, onClick = { scope.launch { settings.setChunkSizeBytes(bytes) } }, label = { Text("${bytes / (1024 * 1024)} MiB") })
                }
            }
            Text(
                "These are starting points, not promises. Speed depends on both phones, the Wi-Fi band and the storage. " +
                    "Run the benchmark on two phones to find what works best for them.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { nav.navigate(Routes.DIAGNOSTICS) }) { Text("Sharing diagnostics") }
                OutlinedButton(onClick = { nav.navigate(Routes.BENCHMARK) }) { Text("Benchmark") }
            }
        }

        Section("About") {
            Text("MOVORA 0.1.0 (debug build)", style = MaterialTheme.typography.titleMedium)
            Text("YOUR MEDIA. YOUR WORLD.", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text("Developer: ADMOSS", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ADMOSSx"))) }) { Text("github.com/ADMOSSx") }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        content()
    }
}
