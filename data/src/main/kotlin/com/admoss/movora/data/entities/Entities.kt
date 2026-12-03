package com.admoss.movora.data.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object MediaType {
    const val MOVIE = "MOVIE"
    const val EPISODE = "EPISODE"
}

@Entity(tableName = "series")
data class SeriesEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val overview: String?,
    val posterUri: String?,
    /** Folder of the series relative to the chosen library folder, e.g. "MOVORA/Better Call Saul". */
    val folderPath: String,
    val addedAt: Long,
)

@Entity(
    tableName = "seasons",
    foreignKeys = [ForeignKey(entity = SeriesEntity::class, parentColumns = ["id"], childColumns = ["seriesId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("seriesId"), Index(value = ["seriesId", "number"], unique = true)],
)
data class SeasonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val seriesId: Long,
    val number: Int,
)

/** One playable file: a movie or an episode (seriesId, seasonNumber and episodeNumber are set for episodes). */
@Entity(
    tableName = "media_items",
    indices = [Index("seriesId"), Index(value = ["relativePath"], unique = true)],
)
data class MediaItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val title: String,
    val seriesId: Long?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val relativePath: String,
    val documentUri: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val posterUri: String?,
    val sha256: String?,
    val addedAt: Long,
    val lastModifiedMs: Long,
    /** True when the user placed this episode by hand; a rescan must not undo it. */
    val manual: Boolean = false,
)

@Entity(
    tableName = "subtitle_tracks",
    foreignKeys = [ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["mediaItemId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("mediaItemId")],
)
data class SubtitleTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaItemId: Long,
    val uri: String,
    val language: String?,
    val label: String?,
    /** e.g. application/x-subrip, derived from the file extension by core's TrackLabels. */
    val mimeType: String?,
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "mediaItemId"],
    foreignKeys = [
        ForeignKey(entity = CollectionEntity::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["mediaItemId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("mediaItemId")],
)
data class CollectionItemEntity(
    val collectionId: Long,
    val mediaItemId: Long,
    val position: Int,
)

@Entity(
    tableName = "playback_progress",
    foreignKeys = [ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["mediaItemId"], onDelete = ForeignKey.CASCADE)],
)
data class PlaybackProgressEntity(
    @PrimaryKey val mediaItemId: Long,
    val positionMs: Long,
    val durationMs: Long,
    val lastWatchedAt: Long,
    val audioTrackId: String?,
    val subtitleTrackId: String?,
)

@Entity(
    tableName = "favorites",
    foreignKeys = [ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["mediaItemId"], onDelete = ForeignKey.CASCADE)],
)
data class FavoriteEntity(
    @PrimaryKey val mediaItemId: Long,
    val addedAt: Long,
)

/** Cached hashes for files the user shares; validated by core's HashCacheRules before every use. */
@Entity(tableName = "file_hash_cache")
data class FileHashCacheEntity(
    @PrimaryKey val uri: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val headTailFingerprint: String,
    val chunkSize: Long,
    val algorithmVersion: Int,
    val fileSha256: String,
    /** The chunk hashes, one per line. */
    val chunkSha256Lines: String,
)

@Entity(tableName = "transfer_sessions")
data class TransferSessionEntity(
    @PrimaryKey val sessionId: String,
    /** "SENDER" or "RECEIVER". */
    val role: String,
    /** A core SessionState name. */
    val state: String,
    val title: String,
    val totalBytes: Long,
    val doneBytes: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "transfer_files",
    primaryKeys = ["sessionId", "fileId"],
    foreignKeys = [ForeignKey(entity = TransferSessionEntity::class, parentColumns = ["sessionId"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE)],
)
data class TransferFileEntity(
    val sessionId: String,
    val fileId: String,
    val relativePath: String,
    val sizeBytes: Long,
    /** A core FileState name. */
    val state: String,
    val completedChunks: Int,
    val totalChunks: Int,
)
