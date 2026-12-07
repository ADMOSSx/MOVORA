package com.admoss.movora.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.bench.BenchPhase
import com.admoss.movora.core.bench.BenchRun
import com.admoss.movora.core.bench.BenchmarkCsv
import com.admoss.movora.core.bench.BenchmarkPlan
import com.admoss.movora.core.manifest.FileRole
import com.admoss.movora.core.manifest.ManifestPlanner
import com.admoss.movora.core.manifest.ShareFile
import com.admoss.movora.core.manifest.ShareMovie
import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.storage.StorageMode
import com.admoss.movora.core.transfer.TransferSettings
import com.admoss.movora.data.saf.SafDocs
import com.admoss.movora.navigation.Routes
import com.admoss.movora.sharing.FileHasher
import com.admoss.movora.sharing.HashCacheStore
import com.admoss.movora.sharing.LocalBenchmarks
import com.admoss.movora.sharing.Permissions
import com.admoss.movora.sharing.TransferLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Finds out where the time goes. Everything shown is a measurement from this phone; nothing is a promise. The real
 * phone-to-phone test is an ordinary transfer of a generated file, whose speed is logged automatically when it completes.
 */
@Composable
fun BenchmarkScreen(app: MovoraApp, nav: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val log = remember { TransferLog(context) }
    val bench = remember { LocalBenchmarks(context) }
    var runs by remember { mutableStateOf(log.all()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var sizeMb by remember { mutableStateOf(256) }
    var mode by remember { mutableStateOf(StorageMode.DIRECT) }
    LaunchedEffect(Unit) { mode = app.settings.storageMode.first()?.let { runCatching { StorageMode.valueOf(it) }.getOrNull() } ?: StorageMode.DIRECT }

    suspend fun folder(): Uri? = app.settings.storageFolderUri.first()?.let { Uri.parse(it) }
    fun work(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try { block() } catch (e: Exception) { status = "Failed: ${e.message ?: e::class.simpleName}" }
            runs = log.all()
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("Benchmark", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Speed depends on both phones, the Wi-Fi band, the storage and the encryption work. These tests measure each part " +
                    "so you can see what limits you. All numbers are measured on this phone just now; none is a guarantee.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Test size", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(64, 256, 1024).forEach { mb -> FilterChip(sizeMb == mb, { sizeMb = mb }, { Text(if (mb >= 1000) "1 GB" else "$mb MB") }) }
            }

            Text("On this phone only", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                work {
                    val tree = folder() ?: error("Choose your library folder first.")
                    val chunk = app.settings.chunkSizeBytes.first()
                    status = "Writing $sizeMb MB to your library folder…"
                    log.append(bench.diskWrite(tree, mode, sizeMb, chunk))
                    status = "Reading it back…"
                    bench.diskRead(tree, mode, chunk)?.let { log.append(it) }
                    status = "Storage test finished."
                }
            }) { Text("Test storage speed") }
            Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                work {
                    val suites = bench.tlsSuites()
                    if (suites.isEmpty()) error("This phone reports no TLS 1.3 cipher suites.")
                    for (suite in suites) {
                        status = "Encrypting $sizeMb MB with $suite…"
                        bench.tlsLoopback(sizeMb, suite, mode)?.let { log.append(it) }
                    }
                    status = "Encryption test finished. This is a processor limit on this phone, not Wi-Fi speed."
                }
            }) { Text("Test encryption speed") }

            Text("Between two phones", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            Text(
                "Send a generated file of the chosen size. The other phone uses Share → Receive as usual and can delete " +
                    "movora-benchmark.bin from its Movies folder afterwards. The measured speed is saved when the transfer completes.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                work {
                    if (Permissions.blocking(context, Role.SENDER).isNotEmpty()) error("Allow nearby-devices access first: start any share once and accept the prompt.")
                    val tree = folder() ?: error("Choose your library folder first.")
                    status = "Creating the $sizeMb MB test file…"
                    val uri = bench.createTestFile(tree, sizeMb)
                    status = "Preparing it…"
                    val chunk = app.settings.chunkSizeBytes.first()
                    val h = FileHasher(context, HashCacheStore(app.database)).hash(uri, chunk)
                    val file = ShareFile(uri.toString(), "movora-benchmark.bin", h.identity.sizeBytes, h.fileSha256, FileRole.VIDEO)
                    val planned = ManifestPlanner.plan(emptyList(), listOf(ShareMovie("Benchmark file", file, null, emptyList())))
                    if (app.coordinator.startSend(planned.manifest, planned.sourceKeyByFileId.mapValues { Uri.parse(it.value) }, "Benchmark file")) {
                        status = null
                        nav.navigate(Routes.SEND)
                    } else status = "Another transfer is already running."
                }
            }) { Text("Send test file") }
            OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { nav.navigate(Routes.RECEIVE) }) { Text("Receive test file") }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }

        HorizontalDivider(Modifier.padding(vertical = 14.dp))
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Results (${runs.size})", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            if (runs.isEmpty()) Text("Nothing measured yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            runs.takeLast(30).reversed().forEach { r -> ResultRow(r) }
            BenchmarkCsv.average(runs.filter { it.config.phase == BenchPhase.FULL_PIPELINE })?.let {
                Text("Average of completed transfers: ${String.format(Locale.ROOT, "%.1f", it)} MB/s", style = MaterialTheme.typography.titleMedium)
            }
            val device = "${Build.MANUFACTURER} ${Build.MODEL}"
            val android = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = runs.isNotEmpty(), onClick = {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("MOVORA benchmark CSV", BenchmarkCsv.encode(device, android, runs)))
                    status = "CSV copied."
                }) { Text("Copy CSV") }
                OutlinedButton(enabled = runs.isNotEmpty() && !busy, onClick = {
                    work {
                        val tree = folder() ?: error("Choose your library folder first.")
                        val name = withContext(Dispatchers.IO) { saveCsv(context, tree, BenchmarkCsv.encode(device, android, runs)) }
                        status = "Saved to MOVORA/Benchmarks/$name in your library folder."
                    }
                }) { Text("Save CSV to folder") }
                OutlinedButton(enabled = runs.isNotEmpty(), onClick = { log.clear(); runs = emptyList() }) { Text("Clear") }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 14.dp))
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Settings worth trying", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(
                "Change Parallel streams and Chunk size in Settings, then send the test file again with each combination. " +
                    "Compare the saved speeds to find the best setting for your two phones.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BenchmarkPlan.sweep(listOf("default"), mode).filter { it.phase == BenchPhase.FULL_PIPELINE }.forEach { Text("• ${it.label()}", style = MaterialTheme.typography.bodyMedium) }
            Text("Defaults today: ${TransferSettings.DEFAULT_STREAMS} streams, ${TransferSettings.DEFAULT_CHUNK_BYTES / (1024 * 1024)} MiB chunks (starting points only).", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ResultRow(r: BenchRun) {
    val speed = BenchmarkCsv.mbPerSecond(r.bytes, r.millis)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(r.config.label(), style = MaterialTheme.typography.bodyMedium)
            Text("${r.role}${r.band?.let { " · $it" } ?: ""}${if (r.screenOn) "" else " · screen off"}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(speed?.let { String.format(Locale.ROOT, "%.1f MB/s", it) } ?: "—", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

private fun saveCsv(context: Context, tree: Uri, text: String): String {
    val docs = SafDocs(context, tree)
    val dir = docs.ensureDirs("MOVORA", "Benchmarks")
    val name = "movora-benchmark-${System.currentTimeMillis()}.csv"
    val id = docs.createFile(dir, name, "text/csv") ?: error("The folder would not create the file.")
    ParcelFileDescriptor.AutoCloseOutputStream(docs.openFd(id, "wt")).use { it.write(text.toByteArray(Charsets.UTF_8)) }
    return name
}
