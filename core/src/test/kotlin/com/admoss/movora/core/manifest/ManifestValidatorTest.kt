package com.admoss.movora.core.manifest

import com.admoss.movora.core.manifest.ManifestFixtures.file
import com.admoss.movora.core.manifest.ManifestFixtures.withFiles
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class ManifestValidatorTest {
    private val plenty = Long.MAX_VALUE

    private fun reasonOf(m: TransferManifest, free: Long = plenty, limits: ManifestLimits = ManifestLimits()): String {
        val v = ManifestValidator.validate(m, free, limits)
        assertTrue(v is ManifestVerdict.Rejected, "expected rejection, got $v")
        return (v as ManifestVerdict.Rejected).reason
    }

    private fun pathManifest(path: String) = ManifestFixtures.twoSeasons().let { m ->
        m.copy(files = m.files.map { if (it.fileId == "v1") it.copy(relativePath = path) else it })
    }

    @Test fun acceptsNormalTwoSeasonManifest() {
        assertEquals(ManifestVerdict.Ok, ManifestValidator.validate(ManifestFixtures.twoSeasons(), plenty))
    }

    @Test fun rejectsParentTraversal() {
        assertTrue("path" in reasonOf(pathManifest("../evil.mkv")))
        assertTrue("path" in reasonOf(pathManifest("a/../../b.mkv")))
    }

    @Test fun rejectsAbsoluteAndDriveAndBackslashPaths() {
        assertTrue("path" in reasonOf(pathManifest("/etc/passwd")))
        assertTrue("path" in reasonOf(pathManifest("C:/x.mkv")))
        assertTrue("path" in reasonOf(pathManifest("a\\b.mkv")))
    }

    @Test fun rejectsNulControlEmptySegmentAndDotSegments() {
        assertTrue("path" in reasonOf(pathManifest("a\u0000b.mkv")))
        assertTrue("path" in reasonOf(pathManifest("a\u0007b.mkv")))
        assertTrue("path" in reasonOf(pathManifest("a//b.mkv")))
        assertTrue("path" in reasonOf(pathManifest("a/./b.mkv")))
        assertTrue("path" in reasonOf(pathManifest("dir/")))
        assertTrue("path" in reasonOf(pathManifest("")))
    }

    @Test fun rejectsHiddenSegmentsSoTheInternalFolderCannotBeSpoofed() {
        assertTrue("path" in reasonOf(pathManifest("Show/.movora/series.json")))
        assertTrue("path" in reasonOf(pathManifest(".hidden/x.mkv")))
        assertTrue("path" in reasonOf(pathManifest("Show/.mkv")))
    }

    @Test fun rejectsPathLongerThan255() {
        assertTrue("path" in reasonOf(pathManifest("a/" + "x".repeat(260) + ".mkv")))
    }

    @Test fun rejectsDuplicateFileIdAndDuplicatePath() {
        assertTrue("duplicate" in reasonOf(withFiles(file("v1", "Other/x.mkv"))))
        assertTrue("duplicate" in reasonOf(withFiles(file("vX", "Show/Season 01/S01E01.mkv"))))
    }

    @Test fun rejectsUnsafeFileIdAndSessionId() {
        assertTrue("id" in reasonOf(withFiles(file("../x", "Other/y.mkv"))))
        assertTrue("id" in reasonOf(ManifestFixtures.twoSeasons().copy(sessionId = "../x")))
    }

    @Test fun rejectsBadHashAndNegativeSize() {
        assertTrue("hash" in reasonOf(withFiles(file("vX", "Other/y.mkv", sha = "zz"))))
        assertTrue("size" in reasonOf(withFiles(file("vX", "Other/y.mkv", size = -1))))
    }

    @Test fun rejectsReferenceToUnknownFile() {
        val m = ManifestFixtures.twoSeasons()
        val s = m.series.single()
        val bad = m.copy(series = listOf(s.copy(episodes = s.episodes + ManifestEpisode(3, 1, null, "missing", emptyList()))))
        assertTrue("unknown file" in reasonOf(bad))
    }

    @Test fun rejectsReferenceWithWrongRole() {
        val m = ManifestFixtures.twoSeasons()
        val s = m.series.single()
        val bad = m.copy(series = listOf(s.copy(posterFileId = "v1")))
        assertTrue("role" in reasonOf(bad))
    }

    @Test fun rejectsDuplicateEpisodeNumbers() {
        val m = ManifestFixtures.twoSeasons()
        val s = m.series.single()
        val bad = m.copy(series = listOf(s.copy(episodes = s.episodes + ManifestEpisode(1, 1, null, "v2", emptyList()))))
        assertTrue("duplicate" in reasonOf(bad))
    }

    @Test fun rejectsUnsupportedVersion() {
        assertTrue("version" in reasonOf(ManifestFixtures.twoSeasons().copy(version = 99)))
    }

    @Test fun rejectsTotalSizeAboveFreeBytes() {
        assertTrue("space" in reasonOf(ManifestFixtures.twoSeasons(), free = 6_059))
        assertEquals(ManifestVerdict.Ok, ManifestValidator.validate(ManifestFixtures.twoSeasons(), 6_060))
    }

    @Test fun rejectsTooManyFiles() {
        assertTrue("files" in reasonOf(ManifestFixtures.twoSeasons(), limits = ManifestLimits(maxFiles = 2)))
    }

    @Test fun sizeSumOverflowIsRejectedNotWrapped() {
        val m = withFiles(file("b1", "Big/1.mkv", Long.MAX_VALUE), file("b2", "Big/2.mkv", Long.MAX_VALUE))
        assertTrue("size" in reasonOf(m))
    }
}
