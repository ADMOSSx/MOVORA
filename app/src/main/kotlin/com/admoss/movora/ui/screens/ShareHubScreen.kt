package com.admoss.movora.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.navigation.Routes

/** The Share tab: receive from a friend, or find something to send. */
@Composable
fun ShareHubScreen(app: MovoraApp, nav: NavController) {
    val ui by app.coordinator.ui.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Share", style = MaterialTheme.typography.headlineMedium)
        Text("Phone to phone, no internet and no cloud.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ui.active) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("A transfer is in progress", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { nav.navigate(Routes.TRANSFER) }) { Text("Show progress") }
                }
            }
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Receive", style = MaterialTheme.typography.titleLarge)
                Text("Scan the code on your friend's screen. The whole series arrives organized, ready to watch.")
                Button(enabled = !ui.active, onClick = { nav.navigate(Routes.RECEIVE) }, modifier = Modifier.fillMaxWidth()) { Text("Receive") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Send", style = MaterialTheme.typography.titleLarge)
                Text("Open a series or movie in your Library and tap Share, or hold a title for more options. You can send a whole series, one season, chosen episodes, movies or a collection.")
                FilledTonalButton(onClick = { nav.navigate(Routes.LIBRARY) }, modifier = Modifier.fillMaxWidth()) { Text("Choose from Library") }
                FilledTonalButton(onClick = { nav.navigate(Routes.COLLECTIONS) }, modifier = Modifier.fillMaxWidth()) { Text("Choose a collection") }
            }
        }
    }
}
