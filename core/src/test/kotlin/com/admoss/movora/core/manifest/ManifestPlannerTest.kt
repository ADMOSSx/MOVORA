package com.admoss.movora.core.manifest

import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class ManifestPlannerTest {
    private fun hash(c: Char) = c.toString().repeat(64)
    private fun video(n: String, name: String = "$n.mkv", sha: String = hash('a'), size: Long = 1000) = ShareFile("content://v/$n", name, size, sha, FileRole.VIDEO)
    private fun sub(n: String, name: String = "$n.srt") = ShareFile("content://s/$n", name, 10, hash('b'), FileRole.SUBTITLE)
    private fun poster(name: String = "cover.PNG") = ShareFile("content://p", name, 50, hash('c'), FileRole.POSTER)

    private fun show(title: String = "Better Call Saul", vararg eps: ShareEpisode, poster: ShareFile? = poster()) =
        ShareSeries(title, "Overview", poster, eps.toList())

    private fun ep(s: Int, e: Int, name: String = "S${s}E$e.mkv", sha: String = hash('a')) =
        ShareEpisode(s, e, "Title $e", video("s${s}e$e", name, sha), listOf(sub("s${s}e$e")))

    private fun plan(series: List<ShareSeries> = emptyList(), movies: List<ShareMovie> = emptyList()) = ManifestPlanner.plan(series, movies)

    @Test fun aTwoSeasonSeriesPassesTheReceiversOwnValidation() {
        val p = plan(listOf(show(eps = arrayOf(ep(1, 1), ep(1, 2), ep(2, 1)))))
        assertEquals(ManifestVerdict.Ok, ManifestValidator.validate(p.manifest, Long.MAX_VALUE))
        assertEquals(MANIFEST_VERSION, p.manifest.version)
    }

    @Test fun filesLandInSeriesAndSeasonFoldersAndKeepTheirNames() {
        val p = plan(listOf(show(eps = arrayOf(ep(1, 1, "pilot.mkv"), ep(2, 3, "three.mkv")))))
        val paths = p.manifest.files.map { it.relativePath }
        assertTrue("Better Call Saul/Season 01/pilot.mkv" in paths)
        assertTrue("Better Call Saul/Season 02/three.mkv" in paths)
        assertTrue("Better Call Saul/Season 01/s1e1.srt" in paths)
    }

    @Test fun specialsGoInASpecialsFolder() {
        val p = plan(listOf(show(eps = arrayOf(ep(0, 1, "extra.mkv")))))
        assertTrue("Better Call Saul/Specials/extra.mkv" in p.manifest.files.map { it.relativePath })
    }

    @Test fun thePosterSitsBesideTheSeasonFoldersWithALowercaseExtension() {
        val p = plan(listOf(show(eps = arrayOf(ep(1, 1)))))
        assertTrue("Better Call Saul/poster.png" in p.manifest.files.map { it.relativePath })
        assertEquals("poster", p.manifest.files.first { it.role == FileRole.POSTER }.relativePath.substringAfterLast('/').substringBefore('.'))
    }

    @Test fun illegalCharactersAndHiddenNamesAreMadeSafe() {
        val p = plan(listOf(show(title = "A:B?", eps = arrayOf(ep(1, 1, ".hidden.mkv")))))
        val paths = p.manifest.files.map { it.relativePath }
        assertTrue(paths.any { it.startsWith("A_B_/Season 01/_.hidden.mkv") }, "paths=$paths")
        assertEquals(ManifestVerdict.Ok, ManifestValidator.validate(p.manifest, Long.MAX_VALUE))
    }

    @Test fun twoFilesWithTheSameNameInOneSeasonGetDistinctPaths() {
        val p = plan(listOf(show(eps = arrayOf(ep(1, 1, "same.mkv"), ep(1, 2, "same.mkv")))))
        val videos = p.manifest.files.filter { it.role == FileRole.VIDEO }.map { it.relativePath }
        assertEquals(2, videos.toSet().size)
        assertTrue("Better Call Saul/Season 01/same (2).mkv" in videos)
    }

    @Test fun moviesGoInTheMoviesFolderWithTheirPosterAndSubtitlesBeside() {
        val m = ShareMovie("Heat", video("heat", "Heat.1995.mkv"), poster("heat.jpg"), listOf(sub("heat", "Heat.1995.en.srt")))
        val p = plan(movies = listOf(m))
        val paths = p.manifest.files.map { it.relativePath }
        assertEquals(setOf("Movies/Heat.1995.mkv", "Movies/heat.jpg", "Movies/Heat.1995.en.srt"), paths.toSet())
        assertEquals("Heat", p.manifest.movies.single().title)
    }

    @Test fun theManifestDescribesEpisodesInOrderWithTitlesAndSubtitleLinks() {
        val p = plan(listOf(show(eps = arrayOf(ep(1, 1), ep(1, 2)))))
        val s = p.manifest.series.single()
        assertEquals("Better Call Saul", s.title)
        assertEquals("Overview", s.overview)
        assertEquals(listOf(1 to 1, 1 to 2), s.episodes.map { it.season to it.episode })
        assertEquals("Title 1", s.episodes[0].title)
        assertEquals(1, s.episodes[0].subtitleFileIds.size)
        assertEquals(s.posterFileId, p.manifest.files.first { it.role == FileRole.POSTER }.fileId)
    }

    @Test fun fileIdsAreUniqueAndSafeAndMapBackToTheirSources() {
        val p = plan(listOf(show(eps = arrayOf(ep(1, 1), ep(2, 1)))), listOf(ShareMovie("M", video("m"), null, emptyList())))
        val ids = p.manifest.files.map { it.fileId }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { Regex("^[A-Za-z0-9_-]{1,64}$").matches(it) })
        assertEquals("content://v/m", p.sourceKeyByFileId.getValue(p.manifest.files.last { it.role == FileRole.VIDEO }.fileId))
        assertEquals(ids.toSet(), p.sourceKeyByFileId.keys)
    }

    @Test fun theSessionIdIsStableForTheSameSelectionAndChangesWithTheContent() {
        val a = plan(listOf(show(eps = arrayOf(ep(1, 1), ep(1, 2)))))
        val same = plan(listOf(show(eps = arrayOf(ep(1, 1), ep(1, 2)))))
        val changed = plan(listOf(show(eps = arrayOf(ep(1, 1), ep(1, 2, sha = hash('z'))))))
        assertEquals(a.manifest.sessionId, same.manifest.sessionId)
        assertNotEquals(a.manifest.sessionId, changed.manifest.sessionId)
        assertTrue(Regex("^[A-Za-z0-9_-]{1,64}$").matches(a.manifest.sessionId))
    }

    @Test fun theSessionIdDoesNotDependOnTheOrderOfSeries() {
        val x = show("Alpha", ep(1, 1))
        val y = show("Beta", ep(1, 1, sha = hash('d')))
        assertEquals(plan(listOf(x, y)).manifest.sessionId, plan(listOf(y, x)).manifest.sessionId)
    }

    @Test fun anEmptySelectionGivesAnEmptyManifest() {
        val p = plan(listOf(show(eps = emptyArray())))
        assertTrue(p.manifest.files.isEmpty() || p.manifest.series.single().episodes.isEmpty())
    }

    @Test fun zeroByteFilesAreCarriedThrough() {
        val z = ShareEpisode(1, 1, null, video("z", "empty.mkv", size = 0), emptyList())
        val p = plan(listOf(show(eps = arrayOf(z), poster = null)))
        assertEquals(0L, p.manifest.files.single().sizeBytes)
        assertEquals(ManifestVerdict.Ok, ManifestValidator.validate(p.manifest, Long.MAX_VALUE))
    }
}
