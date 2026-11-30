package com.admoss.movora.core.parse

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class EpisodeNameParserTest {
    @Test fun parsesSxxEyyWithDotsAndQuality() {
        val p = EpisodeNameParser.parse("Better.Call.Saul.S02E05.1080p.mkv")
        assertEquals(ParsedName("Better Call Saul", 2, listOf(5), null), p)
    }

    @Test fun parsesNxMStyle() {
        val p = EpisodeNameParser.parse("show 1x02.mkv")
        assertEquals(1, p.season)
        assertEquals(listOf(2), p.episodes)
        assertEquals("show", p.title)
    }

    @Test fun parsesMultiEpisodeRange() {
        val p = EpisodeNameParser.parse("Show.S01E01-E02.mkv")
        assertEquals(1, p.season)
        assertEquals(listOf(1, 2), p.episodes)
    }

    @Test fun parsesSeasonZeroSpecials() {
        val p = EpisodeNameParser.parse("Show.S00E03.mkv")
        assertEquals(0, p.season)
        assertEquals(listOf(3), p.episodes)
    }

    @Test fun keepsArabicTitle() {
        val p = EpisodeNameParser.parse("مسلسل.S01E04.mkv")
        assertEquals("مسلسل", p.title)
        assertEquals(1, p.season)
        assertEquals(listOf(4), p.episodes)
    }

    @Test fun parsesLowercaseMarkerAndTwoDigitSeason() {
        val p = EpisodeNameParser.parse("show.s10e12.mp4")
        assertEquals(10, p.season)
        assertEquals(listOf(12), p.episodes)
    }

    @Test fun movieWithYearHasNoSeasonOrEpisodes() {
        val p = EpisodeNameParser.parse("Movie.Name.2019.1080p.mkv")
        assertNull(p.season)
        assertEquals(emptyList(), p.episodes)
        assertEquals(2019, p.year)
        assertEquals("Movie Name", p.title)
    }

    @Test fun yearBeforeEpisodeMarkerIsSplitFromTitle() {
        val p = EpisodeNameParser.parse("Show.2020.S01E02.mkv")
        assertEquals("Show", p.title)
        assertEquals(2020, p.year)
        assertEquals(listOf(2), p.episodes)
    }

    @Test fun fileWithNoSeasonInformationIsNotAnEpisode() {
        val p = EpisodeNameParser.parse("Holiday Video.mp4")
        assertNull(p.season)
        assertEquals(emptyList(), p.episodes)
        assertEquals("Holiday Video", p.title)
    }

    @Test fun seasonComesFromParentFolderWhenNameHasOnlyEpisodeNumber() {
        val p = EpisodeNameParser.parse("04 - Title.mkv", parentFolder = "Season 3")
        assertEquals(3, p.season)
        assertEquals(listOf(4), p.episodes)
    }
}
