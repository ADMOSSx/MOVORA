package com.admoss.movora.core.parse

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
        val seasons = bySeason.mapValues { (_, entries) -> entries.sortedBy { it.episode } }
        val missing = seasons.filterKeys { it != 0 }.mapNotNull { (season, entries) ->
            val present = entries.map { it.episode }.toSet()
            val gaps = (1..present.max()).filter { it !in present }
            if (gaps.isEmpty()) null else season to gaps
        }.toMap()
        return SeriesGroup(title, seasons, missing, extras.distinct().sortedBy { it.relativePath })
    }
}
