package com.admoss.movora.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.transfer.SessionState
import com.admoss.movora.core.transfer.TransferMath
import com.admoss.movora.navigation.Routes
import com.admoss.movora.sharing.FileStatus

/** Live progress. Only measured speed is shown; the time left is labelled as an estimate. */
@Composable
fun TransferScreen(app: MovoraApp, nav: NavController) {
    val ui by app.coordinator.ui.collectAsStateWithLifecycle()
    val fraction = TransferMath.fraction(ui.doneBytes, ui.totalBytes)
    val finished = !ui.active

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (ui.role == Role.RECEIVER) "Receiving" else "Sending", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(ui.title.ifEmpty { "Transfer" }, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { fraction }, modifier = Modifier.size(200.dp), strokeWidth = 12.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.headlineLarge)
                if (ui.state == SessionState.TRANSFERRING) Text(TransferMath.speedText(ui.bytesPerSecond), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        Text("${TransferMath.bytesText(ui.doneBytes)} of ${TransferMath.bytesText(ui.totalBytes)}", style = MaterialTheme.typography.titleMedium)
        if (ui.state == SessionState.TRANSFERRING) {
            Text("Time left (estimated): ${TransferMath.etaText(TransferMath.etaSeconds(ui.totalBytes - ui.doneBytes, ui.bytesPerSecond))}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stateText(ui.state), style = MaterialTheme.typography.titleMedium)
            ui.band?.let { AssistChip(onClick = {}, label = { Text("Wi-Fi $it") }) }
        }
        ui.message?.let { Text(it, color = if (ui.state == SessionState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }

        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(ui.files, key = { it.fileId }) { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(
                        when (f.status) {
                            FileStatus.VERIFIED -> "✓ verified"
                            FileStatus.WAITING -> TransferMath.bytesText(f.sizeBytes)
                            FileStatus.CHANGED -> "changed on sender"
                            FileStatus.FAILED -> "failed"
                        },
                        color = when (f.status) {
                            FileStatus.VERIFIED -> MaterialTheme.colorScheme.primary
                            FileStatus.WAITING -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.error
                        },
                    )
                }
            }
        }
        if (!finished) {
            OutlinedButton(onClick = { app.coordinator.cancel() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        } else {
            if (ui.state == SessionState.COMPLETE) Button(onClick = { app.coordinator.clear(); nav.navigate(Routes.LIBRARY) { popUpTo(Routes.HOME) } }, modifier = Modifier.fillMaxWidth()) { Text("Open library") }
            if ((ui.state == SessionState.INTERRUPTED || ui.state == SessionState.FAILED) && ui.role == Role.SENDER && app.coordinator.canRetry) {
                Button(onClick = { if (app.coordinator.retry()) nav.navigate(Routes.SEND) }, modifier = Modifier.fillMaxWidth()) { Text("Resume sharing") }
            }
            if ((ui.state == SessionState.INTERRUPTED || ui.state == SessionState.FAILED) && ui.role == Role.RECEIVER) {
                Button(onClick = { app.coordinator.clear(); nav.navigate(Routes.RECEIVE) }, modifier = Modifier.fillMaxWidth()) { Text("Scan again to resume") }
            }
            OutlinedButton(onClick = { app.coordinator.clear(); nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) } }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}

private fun stateText(s: SessionState) = when (s) {
    SessionState.PREPARING -> "Preparing…"
    SessionState.WAITING -> "Waiting for the other phone"
    SessionState.CONNECTED -> "Connected"
    SessionState.TRANSFERRING -> "Transferring"
    SessionState.PAUSED -> "Paused"
    SessionState.INTERRUPTED -> "Connection lost — progress is saved"
    SessionState.VERIFYING -> "Verifying files…"
    SessionState.COMPLETE -> "Complete"
    SessionState.FAILED -> "Failed"
    SessionState.CANCELLED -> "Cancelled"
}
