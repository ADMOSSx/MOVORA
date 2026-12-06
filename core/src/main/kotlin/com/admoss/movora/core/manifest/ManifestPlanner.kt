package com.admoss.movora.core.manifest

import com.admoss.movora.core.chunk.Sha256

/** A manifest plus where each of its files is read from on the sender. */
class PlannedShare(val manifest: TransferManifest, val sourceKeyByFileId: Map<String, String>)

/**
 * Turns a selection into the manifest the receiver rebuilds its library from: files land in
 * `<Series>/Season NN/…`, `<Series>/poster.ext` and `Movies/…`, with names made safe and unique. The session id is derived
 * from the files' paths and hashes, so sharing the same selection again resumes the same session.
 */
object ManifestPlanner {
    fun plan(series: List<ShareSeries>, movies: List<ShareMovie>): PlannedShare {
        val files = ArrayList<ManifestFile>()
        val sources = LinkedHashMap<String, String>()
        val usedByDir = HashMap<String, MutableSet<String>>()

        fun add(file: ShareFile, dir: String, preferredName: String = file.name): String {
            val id = "f${files.size}"
            val name = uniqueName(usedByDir.getOrPut(dir.lowercase()) { HashSet() }, safeSegment(preferredName))
            files += ManifestFile(id, "$dir/$name", file.sizeBytes, file.sha256, file.role)
            sources[id] = file.sourceKey
            return id
        }

        val manifestSeries = ArrayList<ManifestSeries>()
        for (s in series) {
            if (s.episodes.isEmpty()) continue
            val seriesDir = safeSegment(s.title)
            val posterId = s.poster?.let { add(it, seriesDir, "poster." + it.name.substringAfterLast('.', "jpg").lowercase()) }
            val episodes = s.episodes.map { e ->
                val dir = "$seriesDir/" + if (e.season == 0) "Specials" else "Season %02d".format(e.season)
                val videoId = add(e.video, dir)
                ManifestEpisode(e.season, e.episode, e.title, videoId, e.subtitles.map { add(it, dir) })
            }
            manifestSeries += ManifestSeries(s.title, posterId, s.overview, episodes)
        }
        val manifestMovies = movies.map { m ->
            val videoId = add(m.video, MOVIES_DIR)
            ManifestMovie(m.title, videoId, m.poster?.let { add(it, MOVIES_DIR) }, m.subtitles.map { add(it, MOVIES_DIR) })
        }
        return PlannedShare(TransferManifest(sessionIdFor(files), MANIFEST_VERSION, files, manifestSeries, manifestMovies), sources)
    }

    private const val MOVIES_DIR = "Movies"

    /** A path segment the receiver's validator accepts: no illegal characters and never starting with a dot. */
    private fun safeSegment(name: String): String {
        val s = NameSanitizer.sanitize(name)
        return if (s.startsWith(".")) "_$s" else s
    }

    private fun uniqueName(used: MutableSet<String>, name: String): String {
        var candidate = name
        var n = 2
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        while (!used.add(candidate.lowercase())) candidate = "$stem ($n)$ext".also { n++ }
        return candidate
    }

    private fun sessionIdFor(files: List<ManifestFile>): String {
        val lines = files.map { "${it.relativePath}|${it.sha256}|${it.sizeBytes}" }.sorted().joinToString("\n")
        return "s" + Sha256.hex(lines.toByteArray(Charsets.UTF_8)).take(24)
    }
}
