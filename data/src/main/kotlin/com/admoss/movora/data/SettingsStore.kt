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

    val storageFolderUri: Flow<String?> = data.map { it[FOLDER] }

    /** The StorageMode name chosen by the folder probe ("DIRECT" or "STAGED"), or null before onboarding. */
    val storageMode: Flow<String?> = data.map { it[STORAGE_MODE] }

    val streamCount: Flow<Int> = data.map { TransferSettings.clampStreams(it[STREAMS] ?: TransferSettings.DEFAULT_STREAMS) }

    val chunkSizeBytes: Flow<Long> = data.map { TransferSettings.clampChunkSize(it[CHUNK] ?: TransferSettings.DEFAULT_CHUNK_BYTES) }

    suspend fun setTheme(mode: ThemeMode) = context.settingsDataStore.edit { it[THEME] = mode.name }

    suspend fun setStorageFolder(uri: String, mode: String) = context.settingsDataStore.edit {
        it[FOLDER] = uri
        it[STORAGE_MODE] = mode
    }

    suspend fun setStreamCount(n: Int) = context.settingsDataStore.edit { it[STREAMS] = TransferSettings.clampStreams(n) }

    suspend fun setChunkSizeBytes(bytes: Long) = context.settingsDataStore.edit { it[CHUNK] = TransferSettings.clampChunkSize(bytes) }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val FOLDER = stringPreferencesKey("storage_folder_uri")
        val STORAGE_MODE = stringPreferencesKey("storage_mode")
        val STREAMS = intPreferencesKey("stream_count")
        val CHUNK = longPreferencesKey("chunk_size_bytes")
    }
}
