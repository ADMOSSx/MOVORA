package com.admoss.movora.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.wire.PairingText
import com.admoss.movora.navigation.Routes
import com.admoss.movora.sharing.Permissions
import com.admoss.movora.ui.components.QrScanner
import java.util.concurrent.atomic.AtomicBoolean

/** Scans the sender's QR code (or takes the typed pairing text) and starts receiving. */
@Composable
fun ReceiveScreen(app: MovoraApp, nav: NavController) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Permissions.blocking(context, Role.RECEIVER).isEmpty()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = Permissions.blocking(context, Role.RECEIVER).isEmpty()
    }
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val handled = remember { AtomicBoolean(false) }

    fun begin(text: String) {
        if (!handled.compareAndSet(false, true)) return
        if (app.coordinator.startReceive(PairingText.normalise(text))) {
            nav.navigate(Routes.TRANSFER) { popUpTo(Routes.RECEIVE) { inclusive = true } }
        } else {
            error = app.coordinator.ui.value.message ?: "That code could not be used."
            handled.set(false)
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Receive", style = MaterialTheme.typography.headlineMedium)
        Text("Ask your friend to open MOVORA → Share → pick something → Share, then scan the code on their screen.", style = MaterialTheme.typography.bodyLarge)
        if (!allowed) {
            Text("MOVORA needs the camera to scan the code, and nearby-devices access to join your friend's phone directly.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { launcher.launch(Permissions.missing(context, Role.RECEIVER).map { it.permission }.toTypedArray()) }) { Text("Allow") }
        } else if (!typing) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))) { QrScanner(onText = ::begin, modifier = Modifier.fillMaxSize()) }
            OutlinedButton(onClick = { typing = true }) { Text("Type the pairing text instead") }
        } else {
            OutlinedTextField(typed, { typed = it }, label = { Text("Pairing text") }, modifier = Modifier.fillMaxWidth(), minLines = 4)
            Button(enabled = typed.isNotBlank(), onClick = { begin(typed) }) { Text("Connect") }
            OutlinedButton(onClick = { typing = false }) { Text("Scan instead") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
