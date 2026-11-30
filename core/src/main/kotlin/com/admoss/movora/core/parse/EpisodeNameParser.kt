package com.admoss.movora.core.parse

data class ParsedName(val title: String, val season: Int?, val episodes: List<Int>, val year: Int?)

/** Extracts title, season, episode(s) and year from a media file name. Never drops non-ASCII letters. */
object EpisodeNameParser {
    private val videoExtensions = setOf("mkv", "mp4", "avi", "mov", "m4v", "wmv", "ts", "webm", "flv", "mpg", "mpeg", "m2ts")
    private const val NOT_WORD = "(?<![\\p{L}\\p{N}])"
    private const val NOT_WORD_AFTER = "(?![\\p{L}\\p{N}])"
    private val sxe = Regex("$NOT_WORD[Ss](\\d{1,3})[Ee](\\d{1,3})(?:-?[Ee](\\d{1,3}))?")
    private val nxm = Regex("$NOT_WORD(\\d{1,2})[xX](\\d{2,3})$NOT_WORD_AFTER")
    private val seasonFolder = Regex("^(?:season|s)\\s*(\\d{1,3})$", RegexOption.IGNORE_CASE)
    private val leadingEpisode = Regex("^(\\d{1,3})$NOT_WORD_AFTER[\\s._-]*")
    private val quality = Regex(
        "$NOT_WORD(480p|576p|720p|1080p|2160p|4k|bluray|brrip|bdrip|webrip|web-dl|webdl|hdtv|dvdrip|x264|x265|h264|h265|hevc|aac|ac3|dts|remux)$NOT_WORD_AFTER",
        RegexOption.IGNORE_CASE,
    )
    private val year = Regex("$NOT_WORD(19\\d{2}|20\\d{2})$NOT_WORD_AFTER")

    fun parse(fileName: String, parentFolder: String? = null): ParsedName {
        val stem = stripExtension(fileName)
        var season: Int? = null
        var episodes: List<Int> = emptyList()
        var titlePart = stem

        val s = sxe.find(stem)
        val n = if (s == null) nxm.find(stem) else null
        if (s != null) {
            season = s.groupValues[1].toInt()
            val first = s.groupValues[2].toInt()
            val last = s.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()
            episodes = if (last != null && last > first) (first..last).toList() else listOf(first)
            titlePart = stem.substring(0, s.range.first)
        } else if (n != null) {
            season = n.groupValues[1].toInt()
            episodes = listOf(n.groupValues[2].toInt())
            titlePart = stem.substring(0, n.range.first)
        } else {
            val folderSeasonNumber = parentFolder?.trim()?.let { seasonFolder.matchEntire(it)?.groupValues?.get(1)?.toInt() }
            val lead = leadingEpisode.find(stem)
            if (folderSeasonNumber != null && lead != null) {
                season = folderSeasonNumber
                episodes = listOf(lead.groupValues[1].toInt())
                titlePart = stem.substring(lead.range.last + 1)
            }
        }
        val (title, y) = cleanTitle(titlePart)
        return ParsedName(title, season, episodes, y)
    }

    private fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && name.substring(dot + 1).lowercase() in videoExtensions) name.substring(0, dot) else name
    }

    private fun cleanTitle(raw: String): Pair<String, Int?> {
        var t = raw.replace('.', ' ').replace('_', ' ')
        quality.find(t)?.let { t = t.substring(0, it.range.first) }
        var y: Int? = null
        val ym = year.find(t)
        if (ym != null && ym.range.first > 0) {
            y = ym.value.toInt()
            t = t.substring(0, ym.range.first)
        }
        t = t.replace(Regex("\\s+"), " ").trim(' ', '-', '(', '[')
        return t to y
    }
}
