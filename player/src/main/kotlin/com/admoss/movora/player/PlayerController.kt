package com.admoss.movora.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.admoss.movora.core.player.PlaybackPolicies
import com.admoss.movora.core.player.TrackLabels
import com.admoss.movora.data.SettingsStore
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.library.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TrackOption(val id: String, val label: String, val language: String?, val selected: Boolean)

data class PlayerUiState(
    val mediaId: Long? = null,
    val title: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val audioTracks: List<TrackOption> = emptyList(),
    val subtitleTracks: List<TrackOption> = emptyList(),
    /** Counts down to the next episode starting by itself; null when no auto-next is pending. */
    val nextEpisodeCountdownMs: Long? = null,
    val nextEpisodeTitle: String? = null,
    val error: String? = null,
)

/**
 * Wraps one Media3 ExoPlayer: resume position, audio and subtitle selection (embedded and external), speed 0.5x to 2x,
 * progress saving, remembered language preferences and automatic next episode.
 * Must be created and used on the main thread; [scope] must run on Dispatchers.Main. Untested until run on a device.
 */
class PlayerController(
    context: Context,
    private val repo: LibraryRepository,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var current: MediaItemEntity? = null
    private var next: MediaItemEntity? = null
    private var tracksRestored = false
    private var savedAudioId: String? = null
    private var savedSubtitleId: String? = null
    private var lastSavedAtMs = 0L
    private var autoNextJob: Job? = null
    private var tickJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) = onTracks(tracks)

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) saveProgress()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) refreshPosition()
            if (playbackState == Player.STATE_ENDED) onEnded()
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(error = error.message ?: "Playback failed") }
        }
    }

    init {
        player.addListener(listener)
        tickJob = scope.launch {
            while (isActive) {
                delay(500)
                refreshPosition()
                if (player.isPlaying && System.currentTimeMillis() - lastSavedAtMs >= PlaybackPolicies.SAVE_INTERVAL_MS) saveProgress()
            }
        }
    }

    fun play(mediaId: Long) {
        scope.launch {
            val item = repo.item(mediaId) ?: return@launch
            load(item)
        }
    }

    private suspend fun load(item: MediaItemEntity) {
        autoNextJob?.cancel()
        saveProgress()
        current = item
        next = null
        tracksRestored = false

        val progress = repo.progressOf(item.id)
        savedAudioId = progress?.audioTrackId
        savedSubtitleId = progress?.subtitleTrackId
        val subtitles = repo.subtitlesOf(item.id).mapNotNull { t ->
            val mime = t.mimeType ?: return@mapNotNull null
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(t.uri)).setMimeType(mime).setLanguage(t.language).setLabel(t.label).build()
        }
        val title = displayTitle(item)
        val mediaItem = MediaItem.Builder()
            .setUri(item.documentUri)
            .setMediaId(item.id.toString())
            .setSubtitleConfigurations(subtitles)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        val start = PlaybackPolicies.resumePositionMs(progress?.positionMs ?: 0, progress?.durationMs ?: item.durationMs)

        // Subtitles stay off until the saved or preferred track is applied.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        player.setMediaItem(mediaItem, start)
        player.prepare()
        player.playWhenReady = true
        _state.value = PlayerUiState(mediaId = item.id, title = title, speed = player.playbackParameters.speed)
    }

    // ---- controls

    fun togglePlay() { if (player.isPlaying) player.pause() else player.play() }

    fun seekBy(deltaMs: Long) {
        val target = (player.currentPosition + deltaMs).coerceAtLeast(0)
        player.seekTo(if (player.duration != C.TIME_UNSET) target.coerceAtMost(player.duration) else target)
        refreshPosition()
    }

    fun seekTo(positionMs: Long) { player.seekTo(positionMs.coerceAtLeast(0)); refreshPosition() }

    fun setSpeed(speed: Float) {
        val s = PlaybackPolicies.clampSpeed(speed)
        player.setPlaybackSpeed(s)
        _state.update { it.copy(speed = s) }
    }

    fun selectAudio(id: String) {
        val (group, index) = locate(id, C.TRACK_TYPE_AUDIO) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index)).build()
        scope.launch { settings.setPreferredAudioLanguage(group.getTrackFormat(index).language) }
    }

    /** Pass null to turn subtitles off. */
    fun selectSubtitle(id: String?) {
        if (id == null) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            scope.launch { settings.setPreferredSubtitleLanguage(null) }
            return
        }
        val (group, index) = locate(id, C.TRACK_TYPE_TEXT) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index)).build()
        scope.launch { settings.setPreferredSubtitleLanguage(group.getTrackFormat(index).language) }
    }

    fun cancelAutoNext() {
        autoNextJob?.cancel()
        _state.update { it.copy(nextEpisodeCountdownMs = null, nextEpisodeTitle = null) }
    }

    fun playNextNow() {
        val n = next ?: return
        autoNextJob?.cancel()
        scope.launch { load(n) }
    }

    fun release() {
        saveProgress()
        tickJob?.cancel()
        autoNextJob?.cancel()
        player.removeListener(listener)
        player.release()
    }

    // ---- internals

    private fun locate(id: String, type: Int): Pair<Tracks.Group, Int>? {
        val parts = id.split(':')
        val groupIndex = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val trackIndex = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val group = player.currentTracks.groups.getOrNull(groupIndex)?.takeIf { it.type == type } ?: return null
        return if (trackIndex in 0 until group.length) group to trackIndex else null
    }

    private fun onTracks(tracks: Tracks) {
        val audio = ArrayList<TrackOption>()
        val text = ArrayList<TrackOption>()
        tracks.groups.forEachIndexed { gi, g ->
            for (ti in 0 until g.length) {
                if (!g.isTrackSupported(ti)) continue
                val f = g.getTrackFormat(ti)
                when (g.type) {
                    C.TRACK_TYPE_AUDIO -> audio += TrackOption("$gi:$ti", TrackLabels.label(f.language, f.label, f.channelCount, audio.size + 1), f.language, g.isTrackSelected(ti))
                    C.TRACK_TYPE_TEXT -> text += TrackOption("$gi:$ti", TrackLabels.label(f.language, f.label, 0, text.size + 1), f.language, g.isTrackSelected(ti))
                }
            }
        }
        _state.update { it.copy(audioTracks = audio, subtitleTracks = text) }
        if (!tracksRestored && (audio.isNotEmpty() || text.isNotEmpty())) {
            tracksRestored = true
            scope.launch { restoreTrackChoices(audio, text) }
        }
    }

    /** Applies what was chosen last time for this title, otherwise the remembered language. */
    private suspend fun restoreTrackChoices(audio: List<TrackOption>, text: List<TrackOption>) {
        val audioId = audio.firstOrNull { it.id == savedAudioId }?.id
            ?: TrackLabels.indexOfPreferred(audio.map { it.language }, settings.preferredAudioLanguage.first())?.let { audio[it].id }
        if (audioId != null) selectAudio(audioId)
        val textId = text.firstOrNull { it.id == savedSubtitleId }?.id
            ?: TrackLabels.indexOfPreferred(text.map { it.language }, settings.preferredSubtitleLanguage.first())?.let { text[it].id }
        if (textId != null) selectSubtitle(textId)
    }

    private fun refreshPosition() {
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
        _state.update { it.copy(positionMs = player.currentPosition, durationMs = duration, isPlaying = player.isPlaying) }
    }

    private fun saveProgress() {
        val item = current ?: return
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
        val position = player.currentPosition
        val audio = _state.value.audioTracks.firstOrNull { it.selected }?.id
        val subtitle = _state.value.subtitleTracks.firstOrNull { it.selected }?.id
        lastSavedAtMs = System.currentTimeMillis()
        // Detached from the screen's scope so leaving the player never loses the last position.
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { repo.saveProgress(item.id, position, duration, audio, subtitle) }
    }

    private fun onEnded() {
        val item = current ?: return
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { repo.saveProgress(item.id, duration, duration, null, null) }
        val seriesId = item.seriesId ?: return
        val season = item.seasonNumber ?: return
        val episode = item.episodeNumber ?: return
        autoNextJob?.cancel()
        autoNextJob = scope.launch {
            val all = repo.episodesOfSeries(seriesId).filter { it.seasonNumber != null && it.episodeNumber != null }
            val slot = PlaybackPolicies.nextEpisode(season to episode, all.map { it.seasonNumber!! to it.episodeNumber!! }) ?: return@launch
            val target = all.firstOrNull { it.seasonNumber == slot.first && it.episodeNumber == slot.second } ?: return@launch
            next = target
            var left = PlaybackPolicies.AUTO_NEXT_COUNTDOWN_MS
            while (left > 0) {
                _state.update { it.copy(nextEpisodeCountdownMs = left, nextEpisodeTitle = displayTitle(target)) }
                delay(100)
                left -= 100
            }
            _state.update { it.copy(nextEpisodeCountdownMs = null, nextEpisodeTitle = null) }
            load(target)
        }
    }

    private fun displayTitle(item: MediaItemEntity): String =
        if (item.seasonNumber != null && item.episodeNumber != null) "S${item.seasonNumber}:E${item.episodeNumber}  ${item.title}" else item.title
}
