package com.admoss.movora.core.parse

import com.admoss.movora.core.manifest.FileRole
import com.admoss.movora.core.manifest.ManifestEpisode
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.ManifestSeries
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class LibrarySidecarTest {
    private val h = "a".repeat(64)
    private fun mf(id: String, path: String, role: FileRole = FileRole.VIDEO) = ManifestFile(id, path, 100, h, role)
    private fun sf(path: String, size: Long = 100) = ScannedFile(path, size)

    private fun sidecar(vararg eps: Triple<Int, Int, String>) = ManifestSeries(
        "Better Call Saul", null, null, eps.map { (s, e, id) -> ManifestEpisode(s, e, "Title $id", id, emptyList()) },
    )

    @Test fun sidecarPlacesAFileWhoseNameCannotBeParsed() {
        val files = listOf(mf("v1", "Show/zzz weird name.mkv"))
        val g = LibraryGrouper.groupWithSidecars(listOf(sf("Show/zzz weird name.mkv")), listOf(sidecar(Triple(1, 1, "v1")) to files))
        assertTrue(g.movies.isEmpty(), "the file must not fall into movies")
        assertEquals(1, g.series.single().seasons.getValue(1).single().episode)
        assertEquals("Show/zzz weird name.mkv", g.series.single().seasons.getValue(1).single().file.relativePath)
    }

    @Test fun sidecarTitleAndNumberingBeatFilenameParsing() {
        val files = listOf(mf("v1", "Show/Show.S09E09.mkv"))
        val g = LibraryGrouper.groupWithSidecars(listOf(sf("Show/Show.S09E09.mkv")), listOf(sidecar(Triple(2, 4, "v1")) to files))
        val s = g.series.single()
        assertEquals("Better Call Saul", s.title)
        assertEquals(listOf(2), s.seasons.keys.toList())
        assertEquals(4, s.seasons.getValue(2).single().episode)
    }

    @Test fun sidecarEntriesWhoseFileIsMissingFromDiskAreDropped() {
        val files = listOf(mf("v1", "Show/a.mkv"), mf("v2", "Show/b.mkv"))
        val g = LibraryGrouper.groupWithSidecars(listOf(sf("Show/a.mkv")), listOf(sidecar(Triple(1, 1, "v1"), Triple(1, 2, "v2")) to files))
        assertEquals(listOf(1), g.series.single().seasons.getValue(1).map { it.episode })
    }

    @Test fun aSidecarSeriesWithNoFilesPresentIsOmitted() {
        val g = LibraryGrouper.groupWithSidecars(emptyList(), listOf(sidecar(Triple(1, 1, "v1")) to listOf(mf("v1", "Show/a.mkv"))))
        assertTrue(g.series.isEmpty())
    }

    @Test fun anExtraUserFileWithTheSameSeriesTitleJoinsAFreeSlot() {
        val files = listOf(mf("v1", "Show/a.mkv"))
        val scanned = listOf(sf("Show/a.mkv"), sf("Show/Better Call Saul S01E03.mkv"))
        val s = LibraryGrouper.groupWithSidecars(scanned, listOf(sidecar(Triple(1, 1, "v1")) to files)).series.single()
        assertEquals(listOf(1, 3), s.seasons.getValue(1).map { it.episode })
        assertEquals(mapOf(1 to listOf(2)), s.missing)
    }

    @Test fun aConflictingExtraFileGoesToExtrasNotOverTheSidecarEpisode() {
        val files = listOf(mf("v1", "Show/a.mkv"))
        val scanned = listOf(sf("Show/a.mkv"), sf("Show/Better Call Saul S01E01.mkv"))
        val s = LibraryGrouper.groupWithSidecars(scanned, listOf(sidecar(Triple(1, 1, "v1")) to files)).series.single()
        assertEquals("Show/a.mkv", s.seasons.getValue(1).single().file.relativePath)
        assertEquals(listOf(sf("Show/Better Call Saul S01E01.mkv")), s.extras)
    }

    @Test fun twoSidecarSeriesStayIndependentAndMoviesAreUntouched() {
        val a = ManifestSeries("Alpha", null, null, listOf(ManifestEpisode(1, 1, null, "a1", emptyList())))
        val b = ManifestSeries("Beta", null, null, listOf(ManifestEpisode(1, 1, null, "b1", emptyList())))
        val g = LibraryGrouper.groupWithSidecars(
            listOf(sf("A/x.mkv"), sf("B/y.mkv"), sf("Movie.2019.mkv")),
            listOf(a to listOf(mf("a1", "A/x.mkv")), b to listOf(mf("b1", "B/y.mkv"))),
        )
        assertEquals(listOf("Alpha", "Beta"), g.series.map { it.title })
        assertEquals(listOf(sf("Movie.2019.mkv")), g.movies)
    }

    @Test fun libraryWithoutSidecarsBehavesExactlyLikePlainGrouping() {
        val files = listOf(sf("Show/Show.S01E01.mkv"), sf("Movie.mkv"))
        assertEquals(LibraryGrouper.group(files), LibraryGrouper.groupWithSidecars(files, emptyList()))
    }

    @Test fun sidecarPathsAreResolvedAgainstTheFolderAboveTheSeriesFolder() {
        val resolved = LibraryGrouper.resolveSidecarPaths("MOVORA/Show", listOf(mf("v1", "Show/Season 01/a.mkv")))
        assertEquals("MOVORA/Show/Season 01/a.mkv", resolved.single().relativePath)
        assertEquals("Show/a.mkv", LibraryGrouper.resolveSidecarPaths("Show", listOf(mf("v1", "Show/a.mkv"))).single().relativePath)
    }

    @Test fun episodesOfASidecarSeriesAreOrderedBySeasonThenEpisode() {
        val files = listOf(mf("v1", "S/1.mkv"), mf("v2", "S/2.mkv"), mf("v3", "S/3.mkv"))
        val g = LibraryGrouper.groupWithSidecars(
            listOf(sf("S/1.mkv"), sf("S/2.mkv"), sf("S/3.mkv")),
            listOf(sidecar(Triple(2, 1, "v1"), Triple(1, 2, "v2"), Triple(1, 1, "v3")) to files),
        )
        val s = g.series.single()
        assertEquals(listOf(1, 2), s.seasons.keys.toList())
        assertEquals(listOf("S/3.mkv", "S/2.mkv"), s.seasons.getValue(1).map { it.file.relativePath })
        assertNull(s.missing[2])
    }

    @Test fun seriesFolderIsTheFolderAboveASeasonFolder() {
        assertEquals("MOVORA/Show", LibraryGrouper.seriesFolderOf("MOVORA/Show/Season 01/a.mkv"))
        assertEquals("Show", LibraryGrouper.seriesFolderOf("Show/S2/a.mkv"))
    }

    @Test fun seriesFolderIsTheParentWhenThereIsNoSeasonFolder() {
        assertEquals("MOVORA/Show", LibraryGrouper.seriesFolderOf("MOVORA/Show/a.mkv"))
        assertEquals("Show", LibraryGrouper.seriesFolderOf("Show/a.mkv"))
    }

    @Test fun seriesFolderOfARootFileIsEmpty() {
        assertEquals("", LibraryGrouper.seriesFolderOf("a.mkv"))
    }
}
