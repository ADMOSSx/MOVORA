package com.admoss.movora.core.manifest

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class SidecarBuilderTest {
    private val m = ManifestFixtures.twoSeasons()
    private val series = m.series.single()

    private fun committed(vararg ids: String) = ids.associateWith { id -> m.files.first { it.fileId == id }.relativePath }

    @Test fun onlyCommittedEpisodesAreKept() {
        val (s, files) = SidecarBuilder.build(series, m.files, committed("v1", "p1"))!!
        assertEquals(listOf(1 to 1), s.episodes.map { it.season to it.episode })
        assertEquals(setOf("v1", "p1"), files.map { it.fileId }.toSet())
    }

    @Test fun committedPathsReplaceTheManifestPaths() {
        val moved = mapOf("v1" to "Show/Season 01/S01E01 (1).mkv")
        val (_, files) = SidecarBuilder.build(series, m.files, moved)!!
        assertEquals("Show/Season 01/S01E01 (1).mkv", files.single { it.fileId == "v1" }.relativePath)
    }

    @Test fun subtitlesAreKeptOnlyWhenCommittedToo() {
        val (s1, _) = SidecarBuilder.build(series, m.files, committed("v1"))!!
        assertEquals(emptyList(), s1.episodes.single().subtitleFileIds)
        val (s2, files2) = SidecarBuilder.build(series, m.files, committed("v1", "sub1"))!!
        assertEquals(listOf("sub1"), s2.episodes.single().subtitleFileIds)
        assertEquals(setOf("v1", "sub1"), files2.map { it.fileId }.toSet())
    }

    @Test fun anUncommittedPosterIsDropped() {
        val (s, _) = SidecarBuilder.build(series, m.files, committed("v1"))!!
        assertNull(s.posterFileId)
        val (s2, _) = SidecarBuilder.build(series, m.files, committed("v1", "p1"))!!
        assertEquals("p1", s2.posterFileId)
    }

    @Test fun nothingCommittedYieldsNoSidecar() {
        assertNull(SidecarBuilder.build(series, m.files, emptyMap()))
        assertNull(SidecarBuilder.build(series, m.files, committed("p1", "sub1")))
    }

    @Test fun episodeOrderTitlesAndOverviewArePreserved() {
        val (s, _) = SidecarBuilder.build(series, m.files, committed("v1", "v2", "v3", "sub1"))!!
        assertEquals(series.episodes, s.episodes)
        assertEquals("Overview", s.overview)
        assertEquals("Show", s.title)
    }

    @Test fun seriesFolderIsTheFirstPathSegmentOfTheFirstEpisode() {
        assertEquals("Show", SidecarBuilder.seriesFolder(series, m.files))
    }

    @Test fun seriesFolderIsNullWhenNoEpisodeFileIsKnown() {
        assertNull(SidecarBuilder.seriesFolder(series.copy(episodes = emptyList()), m.files))
    }
}
