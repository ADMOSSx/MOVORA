package com.admoss.movora.core.storage

import com.admoss.movora.core.transfer.FileJournal
import com.admoss.movora.core.transfer.FileState

/**
 * STAGED-mode finalization (spec 8.5): the final file is created only from a fully verified staging copy, and the staging
 * copy survives until the commit is recorded, so a crash mid-copy is repaired by deleting the incomplete final and copying again.
 */
class StagedFinalizer(
    private val staging: FinalizationStorage,
    private val destination: CopyingStorage,
    private val journals: JournalStore,
    private val commit: CommitSink,
) {
    fun finalize(j: FileJournal, existingLibrary: Map<String, String> = emptyMap()): FinalizeOutcome {
        when (j.state) {
            FileState.COMMITTED, FileState.FAILED, FileState.COPYING, FileState.FINALIZING -> return recover(j, existingLibrary)
            FileState.RECEIVING, FileState.VERIFYING -> Unit
        }
        val part = FinalizationMachine.partName(j.fileId)
        val size = staging.sizeOf(part) ?: return fail(j, "staging file $part is missing")
        if (size != j.sizeBytes) return fail(j, "staging file has $size bytes, expected ${j.sizeBytes}")
        if (staging.sha256Of(part) != j.fileSha256) return fail(j, "SHA-256 of the received file does not match the manifest")
        val desired = j.finalName ?: return fail(j, "no target file name")

        return when (val choice = FinalNames.choose(desired, destination.listNames(), existingLibrary, j.fileSha256)) {
            is FinalNames.Choice.Duplicate -> {
                staging.delete(part)
                journals.save(j.copy(state = FileState.COMMITTED, finalName = choice.existingName))
                FinalizeOutcome.DuplicateDiscarded
            }
            is FinalNames.Choice.Use -> {
                val copying = j.copy(state = FileState.COPYING, finalName = choice.name)
                journals.save(copying)
                copyVerifyAndCommit(copying, choice.name)
            }
        }
    }

    fun recover(j: FileJournal, existingLibrary: Map<String, String> = emptyMap()): FinalizeOutcome {
        val part = FinalizationMachine.partName(j.fileId)
        return when (j.state) {
            FileState.COMMITTED -> {
                if (part in staging.listNames()) staging.delete(part)
                j.finalName?.let { FinalizeOutcome.Committed(it) } ?: FinalizeOutcome.Failed("committed journal has no name")
            }
            FileState.FAILED -> FinalizeOutcome.Failed("file previously failed")
            FileState.FINALIZING -> FinalizeOutcome.Failed("a FINALIZING journal belongs to the direct finalizer")
            FileState.RECEIVING, FileState.VERIFYING -> finalize(j, existingLibrary)
            FileState.COPYING -> {
                val chosen = j.finalName ?: return FinalizeOutcome.Failed("copying journal has no name")
                val destGood = destination.sizeOf(chosen) == j.sizeBytes && destination.sha256Of(chosen) == j.fileSha256
                val stagedGood = staging.sizeOf(part) == j.sizeBytes
                when {
                    destGood -> commitDone(j, chosen)
                    stagedGood -> {
                        if (chosen in destination.listNames()) destination.delete(chosen) // incomplete leftover from the crash
                        copyVerifyAndCommit(j, chosen)
                    }
                    else -> FinalizeOutcome.Failed("neither the staging copy nor the destination file is usable")
                }
            }
        }
    }

    private fun copyVerifyAndCommit(j: FileJournal, chosen: String): FinalizeOutcome {
        val part = FinalizationMachine.partName(j.fileId)
        val copied = destination.copyFrom(staging, part, chosen)
        val good = copied && destination.sizeOf(chosen) == j.sizeBytes && destination.sha256Of(chosen) == j.fileSha256
        if (!good) {
            if (chosen in destination.listNames()) destination.delete(chosen) // never leave an incomplete final file behind
            return FinalizeOutcome.Failed("copy to the destination folder failed; the staging copy was kept")
        }
        return commitDone(j, chosen)
    }

    private fun commitDone(j: FileJournal, name: String): FinalizeOutcome {
        val done = j.copy(state = FileState.COMMITTED, finalName = name)
        commit.commit(done, name)
        journals.save(done)
        val part = FinalizationMachine.partName(j.fileId)
        if (part in staging.listNames()) staging.delete(part)
        return FinalizeOutcome.Committed(name)
    }

    private fun fail(j: FileJournal, reason: String): FinalizeOutcome {
        journals.save(j.copy(state = FileState.FAILED))
        return FinalizeOutcome.Failed(reason)
    }
}
