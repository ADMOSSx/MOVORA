package com.admoss.movora.core.storage

import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.transfer.FileState
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class StagedFinalizerTest {
    private val data = bytesOf(1)
    private val userBytes = bytesOf(99)

    private class Setup(val world: World = World()) {
        val staging = FakeFs(world)
        val dest = FakeFs(world)
        val journals = FakeJournals(world)
        val commit = FakeCommit(world)
        val finalizer get() = StagedFinalizer(staging, dest, journals, commit)
    }

    private fun setup(world: World = World(), stagedBytes: ByteArray? = bytesOf(1)): Setup =
        Setup(world).also { if (stagedBytes != null) it.staging.files["file-1.part"] = stagedBytes }

    @Test fun happyPathCopiesCommitsThenDeletesTheStagingCopy() {
        val s = setup()
        assertEquals(FinalizeOutcome.Committed("S01E01.mkv"), s.finalizer.finalize(journalFor(data), emptyMap()))
        assertEquals(
            listOf("journal:COPYING", "copy:file-1.part->S01E01.mkv", "commit:S01E01.mkv", "journal:COMMITTED", "delete:file-1.part"),
            s.world.log,
        )
        assertContentEquals(data, s.dest.files["S01E01.mkv"])
        assertTrue(s.staging.files.isEmpty())
    }

    @Test fun stagingHashMismatchFailsBeforeAnyCopy() {
        val s = setup(stagedBytes = bytesOf(2))
        assertTrue(s.finalizer.finalize(journalFor(data), emptyMap()) is FinalizeOutcome.Failed)
        assertTrue(s.world.log.none { it.startsWith("copy") })
        assertTrue(s.dest.files.isEmpty())
    }

    @Test fun existingUserFileGetsANumberedNameAndStaysIntact() {
        val s = setup(); s.dest.files["S01E01.mkv"] = userBytes
        assertEquals(FinalizeOutcome.Committed("S01E01 (1).mkv"), s.finalizer.finalize(journalFor(data), emptyMap()))
        assertContentEquals(userBytes, s.dest.files["S01E01.mkv"])
    }

    @Test fun duplicateOfRecordedLibraryFileIsDiscardedAndStagingCleaned() {
        val s = setup(); s.dest.files["S01E01.mkv"] = data
        val out = s.finalizer.finalize(journalFor(data), mapOf("S01E01.mkv" to Sha256.hex(data)))
        assertEquals(FinalizeOutcome.DuplicateDiscarded, out)
        assertTrue(s.staging.files.isEmpty())
        assertTrue(s.commit.committed.isEmpty())
    }

    @Test fun failedCopyDeletesTheIncompleteFinalAndKeepsStagingIntact() {
        val s = setup(); s.dest.copyFails = true
        assertTrue(s.finalizer.finalize(journalFor(data), emptyMap()) is FinalizeOutcome.Failed)
        assertFalse("S01E01.mkv" in s.dest.listNames())
        assertTrue("file-1.part" in s.staging.listNames())
        assertEquals(FileState.COPYING, s.journals.saved["file-1"]!!.state)
        assertTrue(s.commit.committed.isEmpty())
    }

    @Test fun crashAtEveryStepThenRecoveryEndsCommittedWithNoStrayFiles() {
        for (crashAt in 1..6) {
            val s = setup(world = World(crashAt))
            val initial = journalFor(data)
            try { s.finalizer.finalize(initial, emptyMap()) } catch (e: SimulatedCrash) { /* power cut */ }
            s.world.crashAt = -1
            val persisted = s.journals.load("file-1") ?: initial
            val out = s.finalizer.recover(persisted)
            assertEquals(FinalizeOutcome.Committed("S01E01.mkv"), out, "crashAt=$crashAt")
            assertEquals(setOf("S01E01.mkv"), s.dest.listNames(), "crashAt=$crashAt")
            assertContentEquals(data, s.dest.files["S01E01.mkv"], "crashAt=$crashAt")
            assertTrue(s.staging.files.isEmpty(), "staging left over at crashAt=$crashAt")
            assertEquals(setOf("S01E01.mkv"), s.commit.committed.keys, "crashAt=$crashAt")
        }
    }

    @Test fun recoverWhenStagingIsGoneAndFinalIsGoodCommitsIt() {
        val s = setup(stagedBytes = null); s.dest.files["S01E01.mkv"] = data
        assertEquals(FinalizeOutcome.Committed("S01E01.mkv"), s.finalizer.recover(journalFor(data, state = FileState.COPYING)))
    }

    @Test fun recoverWhenStagingIsGoneAndFinalIsBadFails() {
        val s = setup(stagedBytes = null); s.dest.files["S01E01.mkv"] = bytesOf(5)
        assertTrue(s.finalizer.recover(journalFor(data, state = FileState.COPYING)) is FinalizeOutcome.Failed)
        assertTrue(s.commit.committed.isEmpty())
    }

    @Test fun recoverOfACommittedJournalRemovesALeftoverStagingFile() {
        val s = setup(); s.dest.files["S01E01.mkv"] = data
        assertEquals(FinalizeOutcome.Committed("S01E01.mkv"), s.finalizer.recover(journalFor(data, state = FileState.COMMITTED)))
        assertTrue(s.staging.files.isEmpty())
    }
}
