package com.admoss.movora.core.parse

import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.ManifestSeries
import java.util.Locale

data class ScannedFile(val relativePath: String, val sizeBytes: Long)

data class EpisodeEntry(val season: Int, val episode: Int, val file: ScannedFile, val duplicateOf: ScannedFile?)

/** [extras] holds files beyond the two best candidates for an episode, so nothing is silently dropped. */
data class SeriesGroup(
    val title: String,
    val seasons: Map<Int, List<EpisodeEntry>>,
    val missing: Map<Int, List<Int>>,
    val extras: List<ScannedFile> = emptyList(),
)

data class GroupedLibrary(val movies: List<ScannedFile>, val series: List<SeriesGroup>)

object LibraryGrouper {
    private val seasonFolder = Regex("^(?:season|s)\\s*\\d{1,3}$", RegexOption.IGNORE_CASE)

    private class Claim(val season: Int, val episode: Int, val file: ScannedFile)

    fun group(files: List<ScannedFile>): GroupedLibrary {
        val movies = mutableListOf<ScannedFile>()
        val titles = LinkedHashMap<String, String>()
        val claims = LinkedHashMap<String, MutableList<Claim>>()

        for (file in files.sortedBy { it.relativePath }) {
            val segments = file.relativePath.split('/')
            val parent = segments.getOrNull(segments.size - 2)
            val parsed = EpisodeNameParser.parse(segments.last(), parent)
            val season = parsed.season
            if (season == null || parsed.episodes.isEmpty()) {
                movies += file
                continue
            }
            val title = seriesTitle(parsed.title, segments)
            val key = title.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
            titles.putIfAbsent(key, title)
            val list = claims.getOrPut(key) { mutableListOf() }
            parsed.episodes.forEach { list += Claim(season, it, file) }
        }

        val series = claims.map { (key, list) -> buildSeries(titles.getValue(key), list) }
            .sortedBy { it.title.lowercase(Locale.ROOT) }
        return GroupedLibrary(movies.sortedBy { it.relativePath }, series)
    }

    private fun seriesTitle(parsedTitle: String, segments: List<String>): String {
        val parent = segments.getOrNull(segments.size - 2)
        val grandparent = segments.getOrNull(segments.size - 3)
        return when {
            parent != null && grandparent != null && seasonFolder.matches(parent.trim()) -> grandparent
            parsedTitle.isNotBlank() -> parsedTitle
            parent != null -> parent
            else -> "Unknown Series"
        }
    }

    private fun buildSeries(title: String, claims: List<Claim>): SeriesGroup {
        val extras = mutableListOf<ScannedFile>()
        val bySeason = sortedMapOf<Int, MutableList<EpisodeEntry>>()
        claims.groupBy { it.season to it.episode }.forEach { (slot, group) ->
            val ranked = group.map { it.file }.distinct().sortedWith(compareByDescending<ScannedFile> { it.sizeBytes }.thenBy { it.relativePath })
            bySeason.getOrPut(slot.first) { mutableListOf() } += EpisodeEntry(slot.first, slot.second, ranked[0], ranked.getOrNull(1))
            extras += ranked.drop(2)
        }
        val entries = bySeason.values.flatten()
        return assemble(title, entries, extras.distinct().sortedBy { it.relativePath })
    }

    /** Orders entries into seasons and works out which episode numbers are missing (never for season 0 specials). */
    private fun assemble(title: String, entries: List<EpisodeEntry>, extras: List<ScannedFile>): SeriesGroup {
        val bySeason = sortedMapOf<Int, List<EpisodeEntry>>()
        entries.groupBy { it.season }.toSortedMap().forEach { (season, list) -> bySeason[season] = list.sortedBy { it.episode } }
        val missing = bySeason.filterKeys { it != 0 }.mapNotNull { (season, list) ->
            val present = list.map { it.episode }.toSet()
            val gaps = (1..present.max()).filter { it !in present }
            if (gaps.isEmpty()) null else season to gaps
        }.toMap()
        return SeriesGroup(title, bySeason, missing, extras)
    }

    /** The folder that holds a series: the folder above a "Season N" folder, otherwise the file's own folder ("" at the root). */
    fun seriesFolderOf(relativePath: String): String {
        val segments = relativePath.split('/')
        val parent = segments.getOrNull(segments.size - 2) ?: return ""
        val folderSegments = if (seasonFolder.matches(parent.trim()) && segments.size >= 3) segments.dropLast(2) else segments.dropLast(1)
        return folderSegments.joinToString("/")
    }

    private fun key(title: String) = title.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    /** Makes a sidecar's manifest-relative file paths relative to the library root: they start one level above the series folder. */
    fun resolveSidecarPaths(seriesFolderPath: String, files: List<ManifestFile>): List<ManifestFile> {
        val base = seriesFolderPath.substringBeforeLast('/', "")
        return files.map { it.copy(relativePath = if (base.isEmpty()) it.relativePath else "$base/${it.relativePath}") }
    }

    /** A series built straight from its sidecar: its numbering and titles are authoritative, files missing on disk are dropped. */
    fun fromSidecar(series: ManifestSeries, files: List<ManifestFile>, present: Map<String, Long>): SeriesGroup {
        val byId = files.associateBy { it.fileId }
        val entries = series.episodes.mapNotNull { e ->
            val path = byId[e.videoFileId]?.relativePath ?: return@mapNotNull null
            val size = present[path] ?: return@mapNotNull null
            EpisodeEntry(e.season, e.episode, ScannedFile(path, size), null)
        }
        return assemble(series.title, entries, emptyList())
    }

    /**
     * Like [group], but series that have a sidecar are taken from it, so a reinstall rebuilds the library exactly as it was.
     * Other files with the same series title join free episode slots; clashes go to the series' extras.
     */
    fun groupWithSidecars(files: List<ScannedFile>, sidecars: List<Pair<ManifestSeries, List<ManifestFile>>>): GroupedLibrary {
        if (sidecars.isEmpty()) return group(files)
        val present = files.associate { it.relativePath to it.sizeBytes }
        val fromSidecars = sidecars.map { (s, f) -> fromSidecar(s, f, present) }.filter { it.seasons.isNotEmpty() }
        val claimed = fromSidecars.flatMap { g -> g.seasons.values.flatten().map { it.file.relativePath } }.toSet()
        val rest = group(files.filter { it.relativePath !in claimed })

        val merged = LinkedHashMap<String, SeriesGroup>()
        for (g in fromSidecars) merged[key(g.title)] = merged[key(g.title)]?.let { merge(it, g) } ?: g
        val standalone = mutableListOf<SeriesGroup>()
        for (p in rest.series) {
            val k = key(p.title)
            val base = merged[k]
            if (base == null) standalone += p else merged[k] = merge(base, p)
        }
        val all = (merged.values + standalone).sortedBy { it.title.lowercase(Locale.ROOT) }
        return GroupedLibrary(rest.movies, all)
    }

    private fun merge(base: SeriesGroup, other: SeriesGroup): SeriesGroup {
        val taken = base.seasons.values.flatten().map { it.season to it.episode }.toSet()
        val entries = base.seasons.values.flatten().toMutableList()
        val extras = base.extras.toMutableList()
        for (e in other.seasons.values.flatten()) {
            if ((e.season to e.episode) in taken) {
                extras += e.file
                e.duplicateOf?.let { extras += it }
            } else {
                entries += e
            }
        }
        extras += other.extras
        return assemble(base.title, entries, extras.distinct().sortedBy { it.relativePath })
    }
}
