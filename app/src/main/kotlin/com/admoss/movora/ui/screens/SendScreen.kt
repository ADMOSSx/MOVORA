package com.admoss.movora.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.transfer.SessionState
import com.admoss.movora.core.wire.PairingText
import com.admoss.movora.navigation.Routes
import com.admoss.movora.sharing.NotReadyReason
import com.admoss.movora.sharing.Permissions
import com.admoss.movora.ui.components.QrImage

/** Shows the QR code while the hotspot waits, and what to fix when it cannot start. */
@Composable
fun SendScreen(app: MovoraApp, nav: NavController) {
    val context = LocalContext.current
    val ui by app.coordinator.ui.collectAsStateWithLifecycle()
    var showManual by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { app.coordinator.retry() }

    LaunchedEffect(ui.state, ui.active) {
        if (ui.active && ui.state in setOf(SessionState.CONNECTED, SessionState.TRANSFERRING, SessionState.VERIFYING)) {
            nav.navigate(Routes.TRANSFER) { popUpTo(Routes.SEND) { inclusive = true } }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Send", style = MaterialTheme.typography.headlineMedium)
        if (ui.title.isNotEmpty()) Text(ui.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val pairing = ui.pairingText
        when {
            pairing != null -> {
                QrImage(pairing)
                Text("On your friend's phone: open MOVORA → Share → Receive, then scan this code.", style = MaterialTheme.typography.bodyLarge)
                ui.band?.let { AssistChip(onClick = {}, label = { Text("Wi-Fi $it") }) }
                OutlinedButton(onClick = { showManual = !showManual }) { Text(if (showManual) "Hide pairing text" else "Camera not working?") }
                if (showManual) {
                    Text("Type or paste this whole text on the other phone (Receive → type it instead):", style = MaterialTheme.typography.bodyMedium)
                    Text(PairingText.group(pairing, 4), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = {
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("MOVORA pairing text", pairing))
                    }) { Text("Copy") }
                }
            }
            ui.notReady != null -> {
                Text(ui.message ?: "Sharing cannot start yet.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                when (ui.notReady) {
                    NotReadyReason.WIFI_OFF -> Button(onClick = { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }) { Text("Open Wi-Fi settings") }
                    NotReadyReason.LOCATION_SWITCH_OFF -> Button(onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text("Open Location settings") }
                    NotReadyReason.PERMISSION_MISSING -> Button(onClick = {
                        permissions.launch(Permissions.missing(context, Role.SENDER).map { it.permission }.toTypedArray())
                    }) { Text("Allow") }
                    else -> Unit
                }
                if (app.coordinator.canRetry) OutlinedButton(onClick = { app.coordinator.retry() }) { Text("Try again") }
            }
            ui.state == SessionState.FAILED || (!ui.active && ui.state != SessionState.PREPARING) -> {
                Text(ui.message ?: "Sharing stopped.", style = MaterialTheme.typography.bodyLarge, color = if (ui.state == SessionState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                if (app.coordinator.canRetry) Button(onClick = { app.coordinator.retry() }) { Text("Try again") }
            }
            else -> {
                CircularProgressIndicator()
                Text(ui.message ?: "Starting the hotspot…", style = MaterialTheme.typography.bodyLarge)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = {
                app.coordinator.cancel()
                app.coordinator.clear()
                nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) }
            }) { Text(if (ui.active) "Cancel" else "Close") }
        }
    }
}
