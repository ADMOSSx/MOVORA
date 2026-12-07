package com.admoss.movora.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.bench.DiagnosticItem
import com.admoss.movora.core.bench.DiagnosticStatus
import com.admoss.movora.core.bench.DiagnosticsReport
import com.admoss.movora.sharing.SharingDiagnostics
import com.admoss.movora.ui.theme.MovoraColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Checks what this phone can do for sharing and produces a report that can be copied into a bug report. */
@Composable
fun DiagnosticsScreen(app: MovoraApp, nav: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diagnostics = remember { SharingDiagnostics(context, app.settings) }
    var base by remember { mutableStateOf<List<DiagnosticItem>?>(null) }
    var hotspot by remember { mutableStateOf<DiagnosticItem?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun runChecks() {
        scope.launch {
            busy = true
            base = diagnostics.run()
            busy = false
        }
    }
    LaunchedEffect(Unit) { runChecks() }

    val items = base?.map { if (it.name == "Hotspot start" && hotspot != null) hotspot!! else it }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("Sharing diagnostics", style = MaterialTheme.typography.titleLarge)
        }
        if (items == null) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("Checking this phone…", Modifier.padding(top = 12.dp))
            }
            return@Column
        }
        Text(DiagnosticsReport.summary(items), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items) { i ->
                Column {
                    Text("${i.name} — ${i.status.name}", style = MaterialTheme.typography.titleMedium, color = colorFor(i.status))
                    if (i.detail.isNotEmpty()) Text(i.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = { runChecks() }) { Text("Run again") }
                OutlinedButton(enabled = !busy, onClick = {
                    scope.launch { busy = true; hotspot = diagnostics.testHotspot(); busy = false }
                }) { Text("Test hotspot") }
            }
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date())
                val report = DiagnosticsReport.format("${Build.MANUFACTURER} ${Build.MODEL}", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", stamp, items)
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("MOVORA diagnostics", report))
            }) { Text("Copy report") }
        }
    }
}

@Composable
private fun colorFor(s: DiagnosticStatus): Color = when (s) {
    DiagnosticStatus.OK -> MovoraColors.Success
    DiagnosticStatus.WARN -> MaterialTheme.colorScheme.primary
    DiagnosticStatus.FAIL -> MaterialTheme.colorScheme.error
    DiagnosticStatus.INFO, DiagnosticStatus.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
}
