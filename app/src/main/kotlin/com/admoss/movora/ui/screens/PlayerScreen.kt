package com.admoss.movora.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import com.admoss.movora.MovoraApp
import com.admoss.movora.core.player.PlaybackPolicies
import com.admoss.movora.player.PlayerController
import com.admoss.movora.player.TrackOption
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private enum class TrackDialog { NONE, AUDIO, SUBTITLES }

/** Full-screen player: tap to show controls, double-tap to skip 10 s, swipe left side for brightness, right side for volume. */
// PlayerView sizing options are marked unstable by Media3.
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
@Composable
fun PlayerScreen(app: MovoraApp, nav: NavController, mediaId: Long) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val controller = remember { PlayerController(context, app.repository, app.settings, scope) }
    val state by controller.state.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableStateOf(0) }
    var dialog by remember { mutableStateOf(TrackDialog.NONE) }
    var hud by remember { mutableStateOf<String?>(null) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    val originalBrightness = remember { activity?.window?.attributes?.screenBrightness ?: -1f }

    LaunchedEffect(mediaId) { controller.play(mediaId) }
    LaunchedEffect(controlsVisible, state.isPlaying, interaction) {
        if (controlsVisible && state.isPlaying) {
            delay(3500)
            controlsVisible = false
        }
    }
    LaunchedEffect(hud) { if (hud != null) { delay(900); hud = null } }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) controller.player.pause() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose {
            controller.release()
            activity?.window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = originalBrightness } }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> PlayerView(ctx).apply { player = controller.player; useController = false; keepScreenOn = true; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT } },
        )

        // Gesture layer: tap toggles controls, double-tap skips, vertical drags change brightness (left) or volume (right), horizontal drag seeks.
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible; interaction++ },
                        onDoubleTap = { p -> if (p.x < size.width / 2) { controller.seekBy(-10_000); hud = "−10 s" } else { controller.seekBy(10_000); hud = "+10 s" } },
                    )
                }
                .pointerInput(Unit) {
                    var volumeAccumulator = 0f
                    var brightness = if (originalBrightness in 0f..1f) originalBrightness else 0.5f
                    detectVerticalDragGestures { change, dragAmount ->
                        val up = -dragAmount / size.height
                        if (change.position.x < size.width / 2) {
                            brightness = (brightness + up).coerceIn(0.02f, 1f)
                            activity?.window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = brightness } }
                            hud = "Brightness ${(brightness * 100).roundToInt()}%"
                        } else {
                            volumeAccumulator += up
                            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                            while (abs(volumeAccumulator) >= 0.08f) {
                                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (volumeAccumulator > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
                                volumeAccumulator -= if (volumeAccumulator > 0) 0.08f else -0.08f
                            }
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            hud = "Volume ${(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max).roundToInt()}%"
                        }
                    }
                }
                .pointerInput(Unit) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = { val delta = (total / size.width * 120_000).toLong(); controller.seekBy(delta); hud = (if (delta >= 0) "+" else "−") + "${abs(delta) / 1000} s" },
                    ) { _, amount -> total += amount }
                },
        )

        hud?.let {
            Surface(Modifier.align(Alignment.Center), shape = RoundedCornerShape(12.dp), color = Color(0xCC000000)) {
                Text(it, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
            }
        }

        AnimatedVisibility(controlsVisible, Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(0x55000000))) {
                Row(Modifier.align(Alignment.TopStart).statusBarsPadding().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                    Text(state.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.weight(1f))
                }
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { controller.seekBy(-10_000); interaction++ }) { Text("−10", color = Color.White, style = MaterialTheme.typography.titleLarge) }
                    IconButton(onClick = { controller.togglePlay(); interaction++ }, modifier = Modifier.width(72.dp).height(72.dp)) {
                        if (state.isPlaying) PauseGlyph() else Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.width(56.dp).height(56.dp))
                    }
                    TextButton(onClick = { controller.seekBy(10_000); interaction++ }) { Text("+10", color = Color.White, style = MaterialTheme.typography.titleLarge) }
                }
                Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(PlaybackPolicies.clock(if (scrubbing) scrubValue.toLong() else state.positionMs), color = Color.White)
                        Slider(
                            value = if (scrubbing) scrubValue else state.positionMs.toFloat(),
                            onValueChange = { scrubbing = true; scrubValue = it; interaction++ },
                            onValueChangeFinished = { controller.seekTo(scrubValue.toLong()); scrubbing = false },
                            valueRange = 0f..maxOf(state.durationMs, 1L).toFloat(),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        )
                        Text(PlaybackPolicies.clock(state.durationMs), color = Color.White)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { val i = PlaybackPolicies.SPEED_STEPS.indexOf(state.speed); controller.setSpeed(PlaybackPolicies.SPEED_STEPS[(i + 1) % PlaybackPolicies.SPEED_STEPS.size]); interaction++ }) {
                            Text("Speed ${state.speed}×", color = Color.White)
                        }
                        TextButton(enabled = state.audioTracks.size > 1, onClick = { dialog = TrackDialog.AUDIO }) { Text("Audio", color = Color.White) }
                        TextButton(onClick = { dialog = TrackDialog.SUBTITLES }) { Text("Subtitles", color = Color.White) }
                    }
                }
            }
        }

        state.error?.let {
            Surface(Modifier.align(Alignment.Center).padding(24.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("This video could not be played", style = MaterialTheme.typography.titleMedium)
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { nav.popBackStack() }) { Text("Back") }
                }
            }
        }

        state.nextEpisodeCountdownMs?.let { left ->
            Surface(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f, fill = false)) {
                        Text("Next episode in ${(left + 999) / 1000} s", style = MaterialTheme.typography.titleMedium)
                        state.nextEpisodeTitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Button(onClick = { controller.playNextNow() }) { Text("Play now") }
                    OutlinedButton(onClick = { controller.cancelAutoNext() }) { Text("Cancel") }
                }
            }
        }
    }

    when (dialog) {
        TrackDialog.AUDIO -> TrackPickerDialog("Audio", state.audioTracks, allowOff = false, onPick = { id -> id?.let { controller.selectAudio(it) } }) { dialog = TrackDialog.NONE }
        TrackDialog.SUBTITLES -> TrackPickerDialog("Subtitles", state.subtitleTracks, allowOff = true, onPick = { controller.selectSubtitle(it) }) { dialog = TrackDialog.NONE }
        TrackDialog.NONE -> Unit
    }
}

@Composable
private fun PauseGlyph() {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(2) { Box(Modifier.width(12.dp).height(40.dp).background(Color.White, RoundedCornerShape(3.dp))) }
    }
}

@Composable
private fun TrackPickerDialog(title: String, tracks: List<TrackOption>, allowOff: Boolean, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(title) },
        text = {
            Column {
                if (allowOff) TextButton(onClick = { onPick(null); onDismiss() }) { Text(if (tracks.none { it.selected }) "● Off" else "Off") }
                if (tracks.isEmpty() && !allowOff) Text("No other tracks.")
                if (tracks.isEmpty() && allowOff) Text("This video has no subtitles. Put a .srt or .vtt file with the same name beside it, then rescan.", style = MaterialTheme.typography.bodyMedium)
                tracks.forEach { t -> TextButton(onClick = { onPick(t.id); onDismiss() }) { Text((if (t.selected) "● " else "") + t.label) } }
            }
        },
    )
}
