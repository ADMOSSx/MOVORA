package com.admoss.movora.core.parse

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class LibraryGrouperTest {
    private fun f(path: String, size: Long = 100) = ScannedFile(path, size)

    @Test fun ordersSeasonsAndEpisodesNumerically() {
        val g = LibraryGrouper.group(listOf(
            f("Show/Show.S02E01.mkv"), f("Show/Show.S01E02.mkv"), f("Show/Show.S01E01.mkv"), f("Show/Show.S01E10.mkv"),
        ))
        val s = g.series.single()
        assertEquals("Show", s.title)
        assertEquals(listOf(1, 2), s.seasons.keys.toList())
        assertEquals(listOf(1, 2, 10), s.seasons.getValue(1).map { it.episode })
    }

    @Test fun reportsMissingEpisodeNumbers() {
        val g = LibraryGrouper.group(listOf(f("Show.S01E01.mkv"), f("Show.S01E02.mkv"), f("Show.S01E04.mkv")))
        assertEquals(mapOf(1 to listOf(3)), g.series.single().missing)
    }

    @Test fun completeSeasonHasNoMissingEntry() {
        val g = LibraryGrouper.group(listOf(f("Show.S01E01.mkv"), f("Show.S01E02.mkv")))
        assertTrue(g.series.single().missing.isEmpty())
    }

    @Test fun twoFilesForSameEpisodeKeepLargerAndPointAtSmaller() {
        val big = f("Show/Show.S01E02.1080p.mkv", 900)
        val small = f("Show/Show.S01E02.480p.mkv", 100)
        val e = LibraryGrouper.group(listOf(small, big)).series.single().seasons.getValue(1).single()
        assertEquals(big, e.file)
        assertEquals(small, e.duplicateOf)
    }

    @Test fun thirdDuplicateIsNotSilentlyDropped() {
        val a = f("a/Show.S01E01.mkv", 900); val b = f("b/Show.S01E01.mkv", 500); val c = f("c/Show.S01E01.mkv", 100)
        val s = LibraryGrouper.group(listOf(c, a, b)).series.single()
        assertEquals(a, s.seasons.getValue(1).single().file)
        assertEquals(b, s.seasons.getValue(1).single().duplicateOf)
        assertEquals(listOf(c), s.extras)
    }

    @Test fun multiEpisodeFileFillsBothEpisodes() {
        val file = f("Show.S01E01-E02.mkv")
        val eps = LibraryGrouper.group(listOf(file)).series.single().seasons.getValue(1)
        assertEquals(listOf(1, 2), eps.map { it.episode })
        assertTrue(eps.all { it.file == file && it.duplicateOf == null })
    }

    @Test fun filesWithoutSeasonInfoBecomeMovies() {
        val g = LibraryGrouper.group(listOf(f("Movie.Name.2019.1080p.mkv"), f("Show.S01E01.mkv")))
        assertEquals(listOf(f("Movie.Name.2019.1080p.mkv")), g.movies)
        assertEquals(1, g.series.size)
    }

    @Test fun seriesTitleComesFromFolderAboveSeasonFolder() {
        val g = LibraryGrouper.group(listOf(f("Better Call Saul/Season 3/04 - Pimento.mkv")))
        val s = g.series.single()
        assertEquals("Better Call Saul", s.title)
        assertEquals(listOf(4), s.seasons.getValue(3).map { it.episode })
    }

    @Test fun sameSeriesInDifferentCaseIsOneSeries() {
        val g = LibraryGrouper.group(listOf(f("show.s01e01.mkv"), f("Show.S01E02.mkv")))
        assertEquals(1, g.series.size)
        assertEquals(2, g.series.single().seasons.getValue(1).size)
    }

    @Test fun specialsSeasonZeroNeverReportsMissing() {
        val g = LibraryGrouper.group(listOf(f("Show.S00E01.mkv"), f("Show.S00E05.mkv")))
        assertNull(g.series.single().missing[0])
    }
}
