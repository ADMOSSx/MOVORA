package com.admoss.movora.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.admoss.movora.core.transfer.TransferSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { DARK, LIGHT, SYSTEM }

private val Context.settingsDataStore by preferencesDataStore(name = "movora_settings")

/** User preferences. Dark is the default theme; transfer parameters are clamped to the values core accepts. */
class SettingsStore(private val context: Context) {
    private val data: Flow<Preferences> get() = context.settingsDataStore.data

    val theme: Flow<ThemeMode> = data.map { p ->
        runCatching { ThemeMode.valueOf(p[THEME] ?: ThemeMode.DARK.name) }.getOrDefault(ThemeMode.DARK)
    }

    val storageFolderUri: Flow<String?> = data.map { it[FOLDER] }\n\n    val tmdbAccessToken: Flow<String?> = data.map { it[TMDB_ACCESS_TOKEN] }\n\n    suspend fun setTmdbAccessToken(token: String?) {\n        context.settingsDataStore.edit {\n            if (token.isNullOrBlank()) it.remove(TMDB_ACCESS_TOKEN) else it[TMDB_ACCESS_TOKEN] = token.trim()\n        }\n    }

    /** The StorageMode name chosen by the folder probe ("DIRECT" or "STAGED"), or null before onboarding. */
    val storageMode: Flow<String?> = data.map { it[STORAGE_MODE] }

    val streamCount: Flow<Int> = data.map { TransferSettings.clampStreams(it[STREAMS] ?: TransferSettings.DEFAULT_STREAMS) }

    val chunkSizeBytes: Flow<Long> = data.map { TransferSettings.clampChunkSize(it[CHUNK] ?: TransferSettings.DEFAULT_CHUNK_BYTES) }

    /** Language remembered from the last track the user picked (for example "en"), or null. */
    val preferredAudioLanguage: Flow<String?> = data.map { it[AUDIO_LANGUAGE] }
    val preferredSubtitleLanguage: Flow<String?> = data.map { it[SUBTITLE_LANGUAGE] }

    suspend fun setPreferredAudioLanguage(language: String?) {
        context.settingsDataStore.edit {
            if (language.isNullOrBlank()) it.remove(AUDIO_LANGUAGE) else it[AUDIO_LANGUAGE] = language
        }
    }

    suspend fun setPreferredSubtitleLanguage(language: String?) {
        context.settingsDataStore.edit {
            if (language.isNullOrBlank()) it.remove(SUBTITLE_LANGUAGE) else it[SUBTITLE_LANGUAGE] = language
        }
    }

    suspend fun setTheme(mode: ThemeMode) {
        context.settingsDataStore.edit { it[THEME] = mode.name }
    }

    suspend fun setStorageFolder(uri: String, mode: String) {
        context.settingsDataStore.edit {
            it[FOLDER] = uri
            it[STORAGE_MODE] = mode
        }
    }

    suspend fun setStreamCount(n: Int) {
        context.settingsDataStore.edit { it[STREAMS] = TransferSettings.clampStreams(n) }
    }

    suspend fun setChunkSizeBytes(bytes: Long) {
        context.settingsDataStore.edit { it[CHUNK] = TransferSettings.clampChunkSize(bytes) }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")\n        val TMDB_ACCESS_TOKEN = stringPreferencesKey("tmdb_access_token")
        val FOLDER = stringPreferencesKey("storage_folder_uri")
        val STORAGE_MODE = stringPreferencesKey("storage_mode")
        val STREAMS = intPreferencesKey("stream_count")
        val CHUNK = longPreferencesKey("chunk_size_bytes")
        val AUDIO_LANGUAGE = stringPreferencesKey("preferred_audio_language")
        val SUBTITLE_LANGUAGE = stringPreferencesKey("preferred_subtitle_language")
    }
}
