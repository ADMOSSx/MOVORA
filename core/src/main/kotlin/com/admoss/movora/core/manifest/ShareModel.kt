package com.admoss.movora.core.manifest

/** One file offered for sharing. [sourceKey] identifies where to read it (a content Uri) and never leaves the sender. */
data class ShareFile(val sourceKey: String, val name: String, val sizeBytes: Long, val sha256: String, val role: FileRole)

data class ShareEpisode(val season: Int, val episode: Int, val title: String?, val video: ShareFile, val subtitles: List<ShareFile>)

data class ShareSeries(val title: String, val overview: String?, val poster: ShareFile?, val episodes: List<ShareEpisode>)

data class ShareMovie(val title: String, val video: ShareFile, val poster: ShareFile?, val subtitles: List<ShareFile>)

/** What part of a series to send. Season 0 is the specials. */
sealed interface ShareScope {
    object Entire : ShareScope
    data class Season(val number: Int) : ShareScope
    data class Episodes(val picks: Set<Pair<Int, Int>>) : ShareScope
}

object ShareSelection {
    /** The series reduced to [scope], episodes ordered by season then episode; poster and subtitles come along. */
    fun select(series: ShareSeries, scope: ShareScope): ShareSeries {
        val chosen = when (scope) {
            ShareScope.Entire -> series.episodes
            is ShareScope.Season -> series.episodes.filter { it.season == scope.number }
            is ShareScope.Episodes -> series.episodes.filter { (it.season to it.episode) in scope.picks }
        }
        return series.copy(episodes = chosen.sortedWith(compareBy({ it.season }, { it.episode })))
    }
}
