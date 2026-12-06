package com.admoss.movora.core.manifest

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.junit.jupiter.api.Test

class ShareSelectionTest {
    private val h = "a".repeat(64)
    private fun video(n: String) = ShareFile("content://v/$n", "$n.mkv", 1000, h, FileRole.VIDEO)
    private fun sub(n: String) = ShareFile("content://s/$n", "$n.srt", 10, h, FileRole.SUBTITLE)
    private fun ep(s: Int, e: Int) = ShareEpisode(s, e, "T$s$e", video("s${s}e$e"), listOf(sub("s${s}e$e")))
    private val poster = ShareFile("content://p", "poster.jpg", 50, h, FileRole.POSTER)
    private val series = ShareSeries("Show", "About", poster, listOf(ep(1, 1), ep(1, 2), ep(2, 1), ep(2, 2), ep(0, 1)))

    @Test fun entireSeriesKeepsEveryEpisodeAndThePoster() {
        val s = ShareSelection.select(series, ShareScope.Entire)
        assertEquals(series.episodes.size, s.episodes.size)
        assertEquals(poster, s.poster)
        assertEquals("Show", s.title)
    }

    @Test fun oneSeasonKeepsOnlyThatSeasonInOrder() {
        val s = ShareSelection.select(series, ShareScope.Season(1))
        assertEquals(listOf(1 to 1, 1 to 2), s.episodes.map { it.season to it.episode })
    }

    @Test fun specialsAreSeasonZero() {
        assertEquals(listOf(0 to 1), ShareSelection.select(series, ShareScope.Season(0)).episodes.map { it.season to it.episode })
    }

    @Test fun selectedEpisodesAreKeptOrderedBySeasonThenEpisode() {
        val s = ShareSelection.select(series, ShareScope.Episodes(setOf(2 to 2, 1 to 1, 2 to 1)))
        assertEquals(listOf(1 to 1, 2 to 1, 2 to 2), s.episodes.map { it.season to it.episode })
    }

    @Test fun subtitlesTravelWithTheirEpisode() {
        val s = ShareSelection.select(series, ShareScope.Episodes(setOf(1 to 2)))
        assertEquals("s1e2.srt", s.episodes.single().subtitles.single().name)
    }

    @Test fun aSeasonWithNoEpisodesGivesAnEmptySelection() {
        assertEquals(emptyList(), ShareSelection.select(series, ShareScope.Season(9)).episodes)
        assertEquals(emptyList(), ShareSelection.select(series, ShareScope.Episodes(emptySet())).episodes)
    }

    @Test fun theOriginalSeriesIsNotChanged() {
        ShareSelection.select(series, ShareScope.Season(2))
        assertEquals(5, series.episodes.size)
        assertNotNull(series.poster)
    }
}
