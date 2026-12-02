package com.admoss.movora.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.admoss.movora.data.entities.CollectionEntity
import com.admoss.movora.data.entities.CollectionItemEntity
import com.admoss.movora.data.entities.FavoriteEntity
import com.admoss.movora.data.entities.FileHashCacheEntity
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.data.entities.PlaybackProgressEntity
import com.admoss.movora.data.entities.SeasonEntity
import com.admoss.movora.data.entities.SeriesEntity
import com.admoss.movora.data.entities.SubtitleTrackEntity
import com.admoss.movora.data.entities.TransferFileEntity
import com.admoss.movora.data.entities.TransferSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Upsert suspend fun upsert(item: MediaItemEntity): Long

    @Query("SELECT * FROM media_items WHERE id = :id")
    suspend fun byId(id: Long): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE relativePath = :path")
    suspend fun byPath(path: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE type = 'MOVIE' ORDER BY title COLLATE NOCASE")
    fun movies(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE type = 'EPISODE' ORDER BY seriesId, seasonNumber, episodeNumber")
    fun episodes(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items")
    suspend fun allItems(): List<MediaItemEntity>

    @Query("UPDATE media_items SET seasonNumber = :season, episodeNumber = :episode, manual = 1 WHERE id = :id")
    suspend fun placeEpisode(id: Long, season: Int, episode: Int)

    @Query("UPDATE media_items SET durationMs = :durationMs WHERE id = :id")
    suspend fun setDuration(id: Long, durationMs: Long)

    @Query("SELECT * FROM media_items WHERE seriesId = :seriesId ORDER BY seasonNumber, episodeNumber")
    fun episodesOfSeries(seriesId: Long): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE seriesId = :seriesId ORDER BY seasonNumber, episodeNumber")
    suspend fun episodesOfSeriesOnce(seriesId: Long): List<MediaItemEntity>

    @Query("SELECT * FROM media_items ORDER BY addedAt DESC LIMIT :limit")
    fun recentlyAdded(limit: Int): Flow<List<MediaItemEntity>>

    /** Started (10 s or more in) but not finished (more than 90 s left); mirrors core's PlaybackPolicies. */
    @Query(
        "SELECT m.* FROM media_items m JOIN playback_progress p ON p.mediaItemId = m.id " +
            "WHERE p.positionMs >= 10000 AND (p.durationMs <= 0 OR p.durationMs - p.positionMs > 90000) " +
            "ORDER BY p.lastWatchedAt DESC LIMIT :limit",
    )
    fun continueWatching(limit: Int): Flow<List<MediaItemEntity>>

    @Query("SELECT m.* FROM media_items m JOIN favorites f ON f.mediaItemId = m.id ORDER BY f.addedAt DESC")
    fun favorites(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE title LIKE '%' || :query || '%' ESCAPE '\\' ORDER BY title COLLATE NOCASE LIMIT 100")
    fun search(query: String): Flow<List<MediaItemEntity>>

    @Query("DELETE FROM media_items WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM media_items")
    suspend fun clear()

    @Upsert suspend fun upsertSubtitle(track: SubtitleTrackEntity): Long

    @Query("SELECT * FROM subtitle_tracks WHERE mediaItemId = :mediaItemId")
    suspend fun subtitlesOf(mediaItemId: Long): List<SubtitleTrackEntity>

    @Query("DELETE FROM subtitle_tracks WHERE mediaItemId = :mediaItemId")
    suspend fun clearSubtitles(mediaItemId: Long)
}

@Dao
interface SeriesDao {
    @Upsert suspend fun upsert(series: SeriesEntity): Long

    @Query("SELECT * FROM series ORDER BY title COLLATE NOCASE")
    fun all(): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE id = :id")
    suspend fun byId(id: Long): SeriesEntity?

    @Query("SELECT * FROM series WHERE folderPath = :path")
    suspend fun byFolder(path: String): SeriesEntity?

    @Query("SELECT * FROM series WHERE title = :title COLLATE NOCASE LIMIT 1")
    suspend fun byTitle(title: String): SeriesEntity?

    @Upsert suspend fun upsertSeason(season: SeasonEntity): Long

    @Query("SELECT * FROM seasons WHERE seriesId = :seriesId ORDER BY number")
    fun seasonsOf(seriesId: Long): Flow<List<SeasonEntity>>

    @Query("SELECT * FROM seasons WHERE seriesId = :seriesId AND number = :number")
    suspend fun season(seriesId: Long, number: Int): SeasonEntity?

    @Query("DELETE FROM series WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM series")
    suspend fun clear()

    @Query("SELECT * FROM series")
    suspend fun allOnce(): List<SeriesEntity>
}

@Dao
interface CollectionDao {
    @Insert suspend fun insert(collection: CollectionEntity): Long

    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE")
    fun all(): Flow<List<CollectionEntity>>

    @Query("UPDATE collections SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addItem(item: CollectionItemEntity)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND mediaItemId = :mediaItemId")
    suspend fun removeItem(collectionId: Long, mediaItemId: Long)

    @Query(
        "SELECT m.* FROM media_items m JOIN collection_items c ON c.mediaItemId = m.id " +
            "WHERE c.collectionId = :collectionId ORDER BY c.position",
    )
    fun itemsOf(collectionId: Long): Flow<List<MediaItemEntity>>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM collection_items WHERE collectionId = :collectionId")
    suspend fun nextPosition(collectionId: Long): Int
}

@Dao
interface ProgressDao {
    @Upsert suspend fun upsert(progress: PlaybackProgressEntity)

    @Query("SELECT * FROM playback_progress WHERE mediaItemId = :mediaItemId")
    suspend fun get(mediaItemId: Long): PlaybackProgressEntity?

    @Query("DELETE FROM playback_progress WHERE mediaItemId = :mediaItemId")
    suspend fun clear(mediaItemId: Long)
}

@Dao
interface FavoriteDao {
    @Upsert suspend fun add(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaItemId = :mediaItemId")
    suspend fun remove(mediaItemId: Long)

    @Query("SELECT mediaItemId FROM favorites")
    fun ids(): Flow<List<Long>>
}

@Dao
interface HashCacheDao {
    @Query("SELECT * FROM file_hash_cache WHERE uri = :uri")
    suspend fun get(uri: String): FileHashCacheEntity?

    @Upsert suspend fun upsert(entry: FileHashCacheEntity)

    @Query("DELETE FROM file_hash_cache WHERE uri = :uri")
    suspend fun delete(uri: String)
}

@Dao
interface TransferDao {
    @Upsert suspend fun upsertSession(session: TransferSessionEntity)

    @Upsert suspend fun upsertFile(file: TransferFileEntity)

    @Query("SELECT * FROM transfer_sessions ORDER BY updatedAt DESC")
    fun sessions(): Flow<List<TransferSessionEntity>>

    @Query("SELECT * FROM transfer_sessions WHERE state NOT IN ('COMPLETE', 'FAILED', 'CANCELLED')")
    suspend fun activeSessions(): List<TransferSessionEntity>

    @Query("SELECT * FROM transfer_sessions WHERE sessionId = :sessionId")
    suspend fun session(sessionId: String): TransferSessionEntity?

    @Query("SELECT * FROM transfer_files WHERE sessionId = :sessionId")
    fun filesOf(sessionId: String): Flow<List<TransferFileEntity>>

    @Query("UPDATE transfer_sessions SET state = :state, doneBytes = :doneBytes, updatedAt = :now WHERE sessionId = :sessionId")
    suspend fun updateProgress(sessionId: String, state: String, doneBytes: Long, now: Long)

    @Delete suspend fun deleteSession(session: TransferSessionEntity)
}
