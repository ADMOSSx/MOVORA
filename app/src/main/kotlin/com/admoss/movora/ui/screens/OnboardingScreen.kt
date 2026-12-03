package com.admoss.movora.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.storage.ProbeEvaluator
import com.admoss.movora.core.storage.StorageMode
import com.admoss.movora.data.saf.StorageProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Step {
    object Idle : Step
    object Checking : Step
    object Rejected : Step
    class Scanning(val mode: StorageMode) : Step
    class Failed(val message: String) : Step
}

/** First run: choose the library folder, test what it supports, and read what is already in it. */
@Composable
fun OnboardingScreen(app: MovoraApp, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<Step>(Step.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            step = Step.Checking
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                val mode = withContext(Dispatchers.IO) { ProbeEvaluator.evaluate(StorageProbe(context).run(uri)) }
                if (mode == StorageMode.REJECTED) {
                    step = Step.Rejected
                    return@launch
                }
                app.settings.setStorageFolder(uri.toString(), mode.name)
                step = Step.Scanning(mode)
                app.repository.rebuildFromFolder(uri)
                onDone()
            } catch (e: Exception) {
                step = Step.Failed(e.message ?: "Something went wrong while reading that folder.")
            }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        Text("MOVORA", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        Text("YOUR MEDIA. YOUR WORLD.", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(36.dp))
        Text("Choose your library folder", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(10.dp))
        Text(
            "Pick the folder where your movies and series live. Media you receive from a friend is saved here too, " +
                "so it stays even if MOVORA is uninstalled.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        when (val s = step) {
            Step.Idle -> Unit
            Step.Checking -> StatusLine("Checking what this folder supports…")
            is Step.Scanning -> StatusLine(
                if (s.mode == StorageMode.DIRECT) "Fast mode available. Reading your library…" else "Compatible mode (one extra copy step). Reading your library…",
            )
            Step.Rejected -> Text("This folder cannot be used: MOVORA could not create and delete files in it. Choose another folder.", color = MaterialTheme.colorScheme.error)
            is Step.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = { picker.launch(null) }, enabled = step !is Step.Checking && step !is Step.Scanning) { Text("Choose folder") }
    }
}

@Composable
private fun StatusLine(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator()
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ComingSoonScreen(title: String) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text("This screen is added in a later step.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
