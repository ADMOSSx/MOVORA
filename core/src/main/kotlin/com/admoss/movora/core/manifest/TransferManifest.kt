package com.admoss.movora.core.manifest

const val MANIFEST_VERSION: Int = 1

enum class FileRole { VIDEO, SUBTITLE, POSTER }

data class ManifestFile(
    val fileId: String,
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val role: FileRole,
)

data class ManifestEpisode(
    val season: Int,
    val episode: Int,
    val title: String?,
    val videoFileId: String,
    val subtitleFileIds: List<String>,
)

data class ManifestSeries(
    val title: String,
    val posterFileId: String?,
    val overview: String?,
    val episodes: List<ManifestEpisode>,
)

data class ManifestMovie(
    val title: String,
    val videoFileId: String,
    val posterFileId: String?,
    val subtitleFileIds: List<String>,
)

data class TransferManifest(
    val sessionId: String,
    val version: Int,
    val files: List<ManifestFile>,
    val series: List<ManifestSeries>,
    val movies: List<ManifestMovie>,
)

/** Thrown when manifest or sidecar text is not structurally what we expect. */
class ManifestFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)
