package com.admoss.movora.core.storage

import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.transfer.FileState
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class FinalizationMachineTest {
    private val data = bytesOf(1)
    private val userBytes = bytesOf(99)

    private class Setup(val world: World = World()) {
        val fs = FakeFs(world)
        val journals = FakeJournals(world)
        val commit = FakeCommit(world)
        val machine get() = FinalizationMachine(fs, journals, commit)
    }

    private fun setup(partBytes: ByteArray? = bytesOf(1), world: World = World()): Setup =
        Setup(world).also { if (partBytes != null) it.fs.files["file-1.part"] = partBytes }

    @Test fun happyPathRunsTheStepsInOrderAndCommitsBeforeMarkingTheJournal() {
        val s = setup()
        val out = s.machine.finalize(journalFor(data), emptyMap())
        assertEquals(FinalizeOutcome.Committed("S01E01.mkv"), out)
        assertEquals(listOf("journal:FINALIZING", "rename:file-1.part->S01E01.mkv", "commit:S01E01.mkv", "journal:COMMITTED"), s.world.log)
        assertEquals(setOf("S01E01.mkv"), s.fs.listNames())
        assertContentEquals(data, s.fs.files["S01E01.mkv"])
        assertEquals(FileState.COMMITTED, s.journals.saved["file-1"]!!.state)
    }

    @Test fun hashMismatchFailsWithoutAnyRenameAndKeepsThePartFile() {
        val s = setup(partBytes = bytesOf(2))
        val out = s.machine.finalize(journalFor(data), emptyMap())
        assertTrue(out is FinalizeOutcome.Failed)
        assertTrue(s.world.log.none { it.startsWith("rename") || it.startsWith("commit") })
        assertTrue("file-1.part" in s.fs.listNames())
        assertEquals(FileState.FAILED, s.journals.saved["file-1"]!!.state)
    }

    @Test fun wrongSizeAndMissingPartFail() {
        val shorter = setup(partBytes = data.copyOf(10))
        assertTrue(shorter.machine.finalize(journalFor(data), emptyMap()) is FinalizeOutcome.Failed)
        assertTrue(shorter.world.log.none { it.startsWith("rename") })
        val missing = setup(partBytes = null)
        assertTrue(missing.machine.finalize(journalFor(data), emptyMap()) is FinalizeOutcome.Failed)
    }

    @Test fun existingUserFileIsNeverOverwrittenAndIncomingGetsANumberedName() {
        val s = setup()
        s.fs.files["S01E01.mkv"] = userBytes
        val out = s.machine.finalize(journalFor(data), emptyMap())
        assertEquals(FinalizeOutcome.Committed("S01E01 (1).mkv"), out)
        assertContentEquals(userBytes, s.fs.files["S01E01.mkv"])
        assertContentEquals(data, s.fs.files["S01E01 (1).mkv"])
    }

    @Test fun collisionIsCaseInsensitive() {
        val s = setup()
        s.fs.files["s01e01.MKV"] = userBytes
        assertEquals(FinalizeOutcome.Committed("S01E01 (1).mkv"), s.machine.finalize(journalFor(data), emptyMap()))
    }

    @Test fun numberedNamesSkipOnesAlreadyTaken() {
        val s = setup()
        s.fs.files["S01E01.mkv"] = userBytes; s.fs.files["S01E01 (1).mkv"] = userBytes
        assertEquals(FinalizeOutcome.Committed("S01E01 (2).mkv"), s.machine.finalize(journalFor(data), emptyMap()))
    }

    @Test fun sameNameWithSameRecordedHashIsDiscardedAsDuplicate() {
        val s = setup()
        s.fs.files["S01E01.mkv"] = data
        val out = s.machine.finalize(journalFor(data), mapOf("S01E01.mkv" to Sha256.hex(data)))
        assertEquals(FinalizeOutcome.DuplicateDiscarded, out)
        assertEquals(setOf("S01E01.mkv"), s.fs.listNames())
        assertTrue(s.world.log.none { it.startsWith("rename") || it.startsWith("commit") })
    }

    @Test fun sameNameWithDifferentRecordedHashGetsANumberedName() {
        val s = setup()
        s.fs.files["S01E01.mkv"] = userBytes
        val out = s.machine.finalize(journalFor(data), mapOf("S01E01.mkv" to Sha256.hex(userBytes)))
        assertEquals(FinalizeOutcome.Committed("S01E01 (1).mkv"), out)
    }

    @Test fun targetNameIsSanitized() {
        val s = setup()
        assertEquals(FinalizeOutcome.Committed("A_B_C.mkv"), s.machine.finalize(journalFor(data, desired = "A:B*C.mkv"), emptyMap()))
    }

    @Test fun providerThatAltersTheNameIsAcceptedAndTheActualNameIsCommitted() {
        val s = setup(); s.fs.renameMode = RenameMode.ALTERS_NAME
        assertEquals(FinalizeOutcome.Committed("S01E01.mkv~"), s.machine.finalize(journalFor(data), emptyMap()))
        assertTrue("S01E01.mkv~" in s.commit.committed)
    }

    @Test fun renameThatFailsLeavesThePartFileAndANonCommittedJournal() {
        val s = setup(); s.fs.renameMode = RenameMode.FAILS_SILENTLY
        assertTrue(s.machine.finalize(journalFor(data), emptyMap()) is FinalizeOutcome.Failed)
        assertTrue("file-1.part" in s.fs.listNames())
        assertTrue(s.commit.committed.isEmpty())
        assertEquals(FileState.FINALIZING, s.journals.saved["file-1"]!!.state)
    }

    @Test fun renameThatReportsFailureButSucceededIsDecidedByTheListing() {
        val s = setup(); s.fs.renameMode = RenameMode.LIES_ABOUT_FAILURE
        assertEquals(FinalizeOutcome.Committed("S01E01.mkv"), s.machine.finalize(journalFor(data), emptyMap()))
    }

    @Test fun crashAtEveryStepThenRecoveryAlwaysEndsCommittedWithNothingLost() {
        for (crashAt in 1..5) {
            val s = setup(world = World(crashAt))
            s.fs.files["S01E01.mkv"] = userBytes
            val initial = journalFor(data)
            try { s.machine.finalize(initial, emptyMap()) } catch (e: SimulatedCrash) { /* power cut */ }
            s.world.crashAt = -1
            val persisted = s.journals.load("file-1") ?: initial
            val out = s.machine.recover(persisted)
            assertEquals(FinalizeOutcome.Committed("S01E01 (1).mkv"), out, "crashAt=$crashAt")
            assertContentEquals(data, s.fs.files["S01E01 (1).mkv"], "crashAt=$crashAt")
            assertContentEquals(userBytes, s.fs.files["S01E01.mkv"], "user file, crashAt=$crashAt")
            assertFalse("file-1.part" in s.fs.listNames(), "crashAt=$crashAt")
            assertEquals(setOf("S01E01 (1).mkv"), s.commit.committed.keys, "crashAt=$crashAt")
        }
    }

    @Test fun recoverOfCommittedAndFailedJournalsReportsTheirStoredOutcome() {
        val s = setup()
        assertEquals(FinalizeOutcome.Committed("x.mkv"), s.machine.recover(journalFor(data, desired = "x.mkv", state = FileState.COMMITTED)))
        assertTrue(s.machine.recover(journalFor(data, state = FileState.FAILED)) is FinalizeOutcome.Failed)
    }

    @Test fun recoverWithBothFilesPresentAndGoodHashDeletesPartAndCommits() {
        val s = setup(); s.fs.files["S01E01.mkv"] = data
        assertEquals(FinalizeOutcome.Committed("S01E01.mkv"), s.machine.recover(journalFor(data, state = FileState.FINALIZING)))
        assertFalse("file-1.part" in s.fs.listNames())
    }

    @Test fun recoverWithBothFilesPresentAndBadFinalHashFailsAndKeepsBoth() {
        val s = setup(); s.fs.files["S01E01.mkv"] = bytesOf(5)
        assertTrue(s.machine.recover(journalFor(data, state = FileState.FINALIZING)) is FinalizeOutcome.Failed)
        assertTrue(s.fs.listNames().containsAll(listOf("file-1.part", "S01E01.mkv")))
        assertTrue(s.commit.committed.isEmpty())
    }

    @Test fun recoverWithCorruptFinalFileFailsAndDoesNotCommit() {
        val s = setup(partBytes = null); s.fs.files["S01E01.mkv"] = bytesOf(5)
        assertTrue(s.machine.recover(journalFor(data, state = FileState.FINALIZING)) is FinalizeOutcome.Failed)
        assertTrue(s.commit.committed.isEmpty())
    }

    @Test fun recoverWithNeitherFileFails() {
        val s = setup(partBytes = null)
        assertTrue(s.machine.recover(journalFor(data, state = FileState.FINALIZING)) is FinalizeOutcome.Failed)
    }
}
