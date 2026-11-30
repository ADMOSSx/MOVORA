package com.admoss.movora.core.manifest

/** JSON (de)serialization of the manifest. Decoding untrusted text only ever throws [ManifestFormatException]. */
object ManifestJson {
    fun encode(m: TransferManifest): String = MiniJson.write(
        linkedMapOf(
            "version" to m.version,
            "sessionId" to m.sessionId,
            "files" to m.files.map(::fileToMap),
            "series" to m.series.map(::seriesToMap),
            "movies" to m.movies.map(::movieToMap),
        ),
    )

    fun decode(text: String): TransferManifest = guarded {
        val root = asMap(MiniJson.parse(text), "manifest")
        TransferManifest(
            sessionId = root.str("sessionId"),
            version = root.int("version"),
            files = root.list("files").map { fileFromMap(asMap(it, "file")) },
            series = root.list("series").map { seriesFromMap(asMap(it, "series")) },
            movies = root.list("movies").map { movieFromMap(asMap(it, "movie")) },
        )
    }

    // ---- shared with SeriesSidecar
    internal fun fileToMap(f: ManifestFile): Map<String, Any?> = linkedMapOf(
        "fileId" to f.fileId, "relativePath" to f.relativePath, "sizeBytes" to f.sizeBytes,
        "sha256" to f.sha256, "role" to f.role.name,
    )

    internal fun fileFromMap(m: Map<String, Any?>) = ManifestFile(
        fileId = m.str("fileId"), relativePath = m.str("relativePath"), sizeBytes = m.long("sizeBytes"),
        sha256 = m.str("sha256"),
        role = try { FileRole.valueOf(m.str("role")) } catch (e: IllegalArgumentException) { throw ManifestFormatException("unknown file role", e) },
    )

    internal fun seriesToMap(s: ManifestSeries): Map<String, Any?> = linkedMapOf(
        "title" to s.title, "posterFileId" to s.posterFileId, "overview" to s.overview,
        "episodes" to s.episodes.map {
            linkedMapOf(
                "season" to it.season, "episode" to it.episode, "title" to it.title,
                "videoFileId" to it.videoFileId, "subtitleFileIds" to it.subtitleFileIds,
            )
        },
    )

    internal fun seriesFromMap(m: Map<String, Any?>) = ManifestSeries(
        title = m.str("title"), posterFileId = m.optStr("posterFileId"), overview = m.optStr("overview"),
        episodes = m.list("episodes").map {
            val e = asMap(it, "episode")
            ManifestEpisode(e.int("season"), e.int("episode"), e.optStr("title"), e.str("videoFileId"), e.strList("subtitleFileIds"))
        },
    )

    private fun movieToMap(m: ManifestMovie): Map<String, Any?> = linkedMapOf(
        "title" to m.title, "videoFileId" to m.videoFileId, "posterFileId" to m.posterFileId,
        "subtitleFileIds" to m.subtitleFileIds,
    )

    private fun movieFromMap(m: Map<String, Any?>) =
        ManifestMovie(m.str("title"), m.str("videoFileId"), m.optStr("posterFileId"), m.strList("subtitleFileIds"))

    internal inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: ManifestFormatException) {
        throw e
    } catch (e: IllegalArgumentException) {
        throw ManifestFormatException(e.message ?: "invalid manifest", e)
    }

    internal fun asMap(v: Any?, what: String): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return (v as? Map<String, Any?>) ?: throw ManifestFormatException("$what must be an object")
    }

    internal fun Map<String, Any?>.str(k: String): String =
        this[k] as? String ?: throw ManifestFormatException("field '$k' must be a string")

    internal fun Map<String, Any?>.optStr(k: String): String? = when (val v = this[k]) {
        null -> null
        is String -> v
        else -> throw ManifestFormatException("field '$k' must be a string or null")
    }

    internal fun Map<String, Any?>.long(k: String): Long =
        this[k] as? Long ?: throw ManifestFormatException("field '$k' must be an integer")

    internal fun Map<String, Any?>.int(k: String): Int {
        val v = long(k)
        if (v < Int.MIN_VALUE || v > Int.MAX_VALUE) throw ManifestFormatException("field '$k' out of range")
        return v.toInt()
    }

    internal fun Map<String, Any?>.list(k: String): List<Any?> =
        this[k] as? List<Any?> ?: throw ManifestFormatException("field '$k' must be an array")

    internal fun Map<String, Any?>.strList(k: String): List<String> =
        list(k).map { it as? String ?: throw ManifestFormatException("field '$k' must contain strings") }
}
