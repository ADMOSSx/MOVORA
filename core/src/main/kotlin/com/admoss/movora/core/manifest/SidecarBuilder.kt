package com.admoss.movora.core.manifest

/** Builds the `.movora/series.json` content from what has actually been committed so far in a transfer. */
object SidecarBuilder {
    /**
     * Keeps only episodes whose video file is committed (and their committed subtitles and poster), with each file's path
     * replaced by where it really ended up. Returns null when no episode is committed yet.
     */
    fun build(
        series: ManifestSeries,
        files: List<ManifestFile>,
        committedPaths: Map<String, String>,
    ): Pair<ManifestSeries, List<ManifestFile>>? {
        val byId = files.associateBy { it.fileId }
        fun committed(id: String?) = id != null && id in committedPaths && id in byId

        val episodes = series.episodes
            .filter { committed(it.videoFileId) }
            .map { it.copy(subtitleFileIds = it.subtitleFileIds.filter { id -> committed(id) }) }
        if (episodes.isEmpty()) return null

        val poster = series.posterFileId?.takeIf { committed(it) }
        val used = LinkedHashSet<String>()
        poster?.let { used += it }
        episodes.forEach { used += it.videoFileId; used += it.subtitleFileIds }
        val outFiles = used.map { id -> byId.getValue(id).copy(relativePath = committedPaths.getValue(id)) }
        return series.copy(posterFileId = poster, episodes = episodes) to outFiles
    }

    /** The folder that holds the series: the first path segment of its first episode, or null when unknown. */
    fun seriesFolder(series: ManifestSeries, files: List<ManifestFile>): String? {
        val first = series.episodes.firstNotNullOfOrNull { e -> files.firstOrNull { it.fileId == e.videoFileId } } ?: return null
        val slash = first.relativePath.indexOf('/')
        return if (slash > 0) first.relativePath.substring(0, slash) else null
    }
}
