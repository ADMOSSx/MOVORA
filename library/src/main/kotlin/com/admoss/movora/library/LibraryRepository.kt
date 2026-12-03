package com.admoss.movora.library

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.admoss.movora.core.parse.EpisodeEntry
import com.admoss.movora.core.player.TrackLabels
import com.admoss.movora.core.parse.LibraryGrouper
import com.admoss.movora.core.parse.ScannedFile
import com.admoss.movora.data.MovoraDatabase
import com.admoss.movora.data.entities.CollectionEntity
import com.admoss.movora.data.entities.CollectionItemEntity
import com.admoss.movora.data.entities.FavoriteEntity
import com.admoss.movora.data.entities.MediaItemEntity
import com.admoss.movora.data.entities.MediaType
import com.admoss.movora.data.entities.PlaybackProgressEntity
import com.admoss.movora.data.entities.SeasonEntity
import com.admoss.movora.data.entities.SeriesEntity
import com.admoss.movora.data.entities.SubtitleTrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

data class SeasonWithEpisodes(val number: Int, val episodes: List<MediaItemEntity>)

data class ShowWithSeasons(val series: SeriesEntity, val seasons: List<SeasonWithEpisodes>)

/**
 * The app's view of the library. The chosen folder is the source of truth: [rebuildFromFolder] rescans it and brings the
 * database in line, keeping watch progress, favorites, collections and hand-placed episodes. Untested until run on a device.
 */
class LibraryRepository(private val context: Context, private val db: MovoraDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val media get() = db.mediaDao()
    private val seriesDao get() = db.seriesDao()

    fun movies(): Flow<List<MediaItemEntity>> = media.movies()
    fun recentlyAdded(limit: Int = 20): Flow<List<MediaItemEntity>> = media.recentlyAdded(limit)
    fun continueWatching(limit: Int = 20): Flow<List<MediaItemEntity>> = media.continueWatching(limit)
    fun favorites(): Flow<List<MediaItemEntity>> = media.favorites()
    fun collections(): Flow<List<CollectionEntity>> = db.collectionDao().all()
    fun collectionItems(collectionId: Long): Flow<List<MediaItemEntity>> = db.collectionDao().itemsOf(collectionId)
    fun favoriteIds(): Flow<List<Long>> = db.favoriteDao().ids()
    fun search(query: String): Flow<List<MediaItemEntity>> = media.search(query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"))

    fun shows(): Flow<List<ShowWithSeasons>> = combine(seriesDao.all(), media.episodes()) { series, episodes ->
        val bySeries = episodes.groupBy { it.seriesId }
        series.map { s ->
            val seasons = (bySeries[s.id] ?: emptyList()).groupBy { it.seasonNumber ?: 0 }.toSortedMap()
                .map { (n, list) -> SeasonWithEpisodes(n, list.sortedBy { it.episodeNumber ?: 0 }) }
            ShowWithSeasons(s, seasons)
        }.filter { it.seasons.isNotEmpty() }
    }

    suspend fun item(id: Long): MediaItemEntity? = media.byId(id)
    suspend fun subtitlesOf(id: Long): List<SubtitleTrackEntity> = media.subtitlesOf(id)
    suspend fun episodesOfSeries(seriesId: Long): List<MediaItemEntity> = media.episodesOfSeriesOnce(seriesId)
    suspend fun progressOf(id: Long): PlaybackProgressEntity? = db.progressDao().get(id)

    suspend fun saveProgress(id: Long, positionMs: Long, durationMs: Long, audioTrackId: String?, subtitleTrackId: String?) {
        db.progressDao().upsert(PlaybackProgressEntity(id, positionMs, durationMs, clock(), audioTrackId, subtitleTrackId))
        if (durationMs > 0) media.setDuration(id, durationMs)
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) {
        if (favorite) db.favoriteDao().add(FavoriteEntity(id, clock())) else db.favoriteDao().remove(id)
    }

    suspend fun createCollection(name: String): Long = db.collectionDao().insert(CollectionEntity(name = name.trim(), createdAt = clock()))
    suspend fun renameCollection(id: Long, name: String) = db.collectionDao().rename(id, name.trim())
    suspend fun deleteCollection(id: Long) = db.collectionDao().delete(id)
    suspend fun removeFromCollection(collectionId: Long, mediaId: Long) = db.collectionDao().removeItem(collectionId, mediaId)

    suspend fun addToCollection(collectionId: Long, mediaId: Long) {
        val dao = db.collectionDao()
        dao.addItem(CollectionItemEntity(collectionId, mediaId, dao.nextPosition(collectionId)))
    }

    /** Manual organization: put an episode where the user says. Survives rescans. */
    suspend fun moveEpisode(mediaId: Long, season: Int, episode: Int) {
        val item = media.byId(mediaId) ?: return
        media.placeEpisode(mediaId, season, episode)
        item.seriesId?.let { sid -> if (seriesDao.season(sid, season) == null) seriesDao.upsertSeason(SeasonEntity(seriesId = sid, number = season)) }
    }

    /** Rescans the chosen folder and brings the database in line with it. */
    suspend fun rebuildFromFolder(treeUri: Uri) = withContext(Dispatchers.IO) {
        val scan = LibraryScanner(context).scan(treeUri)
        val grouped = LibraryGrouper.groupWithSidecars(scan.videos.map { it.file }, scan.sidecars)
        val videoByPath = scan.videos.associateBy { it.file.relativePath }
        val episodeTitles = scan.sidecars.flatMap { (s, _) -> s.episodes.map { Triple(s.title.lowercase(), it.season, it.episode) to it.title } }.toMap()
        val imageByPath = scan.images.associateBy { it.relativePath }
        val now = clock()

        db.withTransaction {
            val existing = media.allItems().associateBy { it.relativePath }
            val keep = HashSet<String>()

            suspend fun upsert(file: ScannedFile, type: String, title: String, seriesId: Long?, season: Int?, episode: Int?, poster: String?): MediaItemEntity? {
                val video = videoByPath[file.relativePath] ?: return null
                val old = existing[file.relativePath]
                val placeByHand = old?.manual == true
                val item = MediaItemEntity(
                    id = old?.id ?: 0, type = type, title = title, seriesId = seriesId,
                    seasonNumber = if (placeByHand) old?.seasonNumber else season,
                    episodeNumber = if (placeByHand) old?.episodeNumber else episode,
                    relativePath = file.relativePath, documentUri = video.docUri.toString(), sizeBytes = file.sizeBytes,
                    durationMs = old?.durationMs ?: 0, posterUri = poster ?: old?.posterUri, sha256 = old?.sha256,
                    addedAt = old?.addedAt ?: now, lastModifiedMs = video.lastModifiedMs, manual = placeByHand,
                )
                val id = media.upsert(item).let { if (it > 0) it else old?.id ?: 0 }
                keep += file.relativePath
                val saved = item.copy(id = id)
                media.clearSubtitles(id)
                subtitlesFor(saved, scan).forEach { media.upsertSubtitle(it) }
                return saved
            }

            for (g in grouped.series) {
                val first = g.seasons.values.flatten().firstOrNull()?.file ?: continue
                val folder = LibraryGrouper.seriesFolderOf(first.relativePath)
                val old = seriesDao.byFolder(folder)
                val poster = posterFor(folder, imageByPath)
                val seriesId = seriesDao.upsert(
                    SeriesEntity(id = old?.id ?: 0, title = g.title, overview = old?.overview, posterUri = poster ?: old?.posterUri, folderPath = folder, addedAt = old?.addedAt ?: now),
                ).let { if (it > 0) it else old?.id ?: 0 }
                for ((season, entries) in g.seasons) {
                    if (seriesDao.season(seriesId, season) == null) seriesDao.upsertSeason(SeasonEntity(seriesId = seriesId, number = season))
                    for (e: EpisodeEntry in entries) {
                        val title = episodeTitles[Triple(g.title.lowercase(), e.season, e.episode)] ?: "Episode ${e.episode}"
                        upsert(e.file, MediaType.EPISODE, title, seriesId, e.season, e.episode, null)
                    }
                }
                (g.extras).forEach { upsert(it, MediaType.EPISODE, it.relativePath.substringAfterLast('/').substringBeforeLast('.'), seriesId, null, null, null) }
            }
            for (m in grouped.movies) {
                val base = m.relativePath.substringBeforeLast('.')
                val poster = scan.images.firstOrNull { it.relativePath.substringBeforeLast('.') == base }?.docUri?.toString()
                upsert(m, MediaType.MOVIE, m.relativePath.substringAfterLast('/').substringBeforeLast('.'), null, null, null, poster)
            }

            existing.values.filter { it.relativePath !in keep }.forEach { media.delete(it.id) }
            seriesDao.allOnce().forEach { s ->
                if (media.episodesOfSeriesOnce(s.id).isEmpty()) seriesDao.delete(s.id)
            }
        }
    }

    private fun posterFor(folder: String, images: Map<String, ScannedAux>): String? {
        for (name in POSTER_NAMES) for (ext in listOf("jpg", "jpeg", "png", "webp")) {
            images[if (folder.isEmpty()) "$name.$ext" else "$folder/$name.$ext"]?.let { return it.docUri.toString() }
        }
        return null
    }

    /** Subtitle files beside the video whose name starts with the video's name, e.g. "S01E01.en.srt" for "S01E01.mkv". */
    private fun subtitlesFor(item: MediaItemEntity, scan: ScanResult): List<SubtitleTrackEntity> {
        val base = item.relativePath.substringBeforeLast('.')
        return scan.subtitles.filter { it.relativePath.startsWith("$base.") || it.relativePath.substringBeforeLast('.') == base }.mapNotNull {
            val mime = TrackLabels.subtitleMime(it.relativePath.substringAfterLast('.')) ?: return@mapNotNull null
            val middle = it.relativePath.removePrefix(base).removeSuffix("." + it.relativePath.substringAfterLast('.')).trim('.')
            SubtitleTrackEntity(
                mediaItemId = item.id, uri = it.docUri.toString(), language = middle.ifEmpty { null },
                label = middle.ifEmpty { "Subtitles" }, mimeType = mime,
            )
        }
    }

    suspend fun hasAnyMedia(): Boolean = media.recentlyAdded(1).first().isNotEmpty()

    private companion object {
        val POSTER_NAMES = listOf("poster", "folder", "cover")
    }
}
