package com.admoss.movora.core.storage

import com.admoss.movora.core.manifest.NameSanitizer
import com.admoss.movora.core.transfer.FileJournal
import com.admoss.movora.core.transfer.FileState

/** The files of one destination folder, as the finalization logic sees them. Implemented over SAF on Android. */
interface FinalizationStorage {
    fun listNames(): Set<String>
    fun sizeOf(name: String): Long?
    fun rename(from: String, to: String): Boolean
    fun delete(name: String): Boolean
    fun sha256Of(name: String): String
}

/** A destination that can also create a file by copying from another storage (STAGED mode). */
interface CopyingStorage : FinalizationStorage {
    fun copyFrom(source: FinalizationStorage, sourceName: String, targetName: String): Boolean
}

/** Records a verified file in the series sidecar and the database. Must be idempotent. */
interface CommitSink {
    fun commit(journal: FileJournal, actualName: String)
}

interface JournalStore {
    fun save(j: FileJournal)
    fun load(fileId: String): FileJournal?
}

sealed interface FinalizeOutcome {
    data class Committed(val name: String) : FinalizeOutcome
    object DuplicateDiscarded : FinalizeOutcome
    data class Failed(val reason: String) : FinalizeOutcome
}

/** Picks the final file name: never overwrites, never duplicates a file the library already records. */
object FinalNames {
    sealed interface Choice {
        data class Use(val name: String) : Choice
        data class Duplicate(val existingName: String) : Choice
    }

    fun choose(desired: String, taken: Set<String>, library: Map<String, String>, fileSha256: String): Choice {
        val name = NameSanitizer.sanitize(desired)
        val clash = taken.firstOrNull { it.equals(name, ignoreCase = true) }
        if (clash != null && library[clash] == fileSha256) return Choice.Duplicate(clash)
        val takenLower = taken.map { it.lowercase() }.toSet()
        if (name.lowercase() !in takenLower) return Choice.Use(name)
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 1
        while (true) {
            val candidate = "$stem ($n)$ext"
            if (candidate.lowercase() !in takenLower) return Choice.Use(candidate)
            n++
        }
    }
}

/**
 * DIRECT-mode finalization of a fully received `<fileId>.part` (spec 8.5): verify, pick a safe name, rename, verify the
 * rename by listing the folder, then commit. Every state change is journaled first, so [recover] can finish or restart
 * after a crash at any point. The caller has already closed the write handle after a final flush.
 */
class FinalizationMachine(
    private val storage: FinalizationStorage,
    private val journals: JournalStore,
    private val commit: CommitSink,
) {
    companion object {
        fun partName(fileId: String): String = "$fileId.part"
    }

    fun finalize(j: FileJournal, existingLibrary: Map<String, String> = emptyMap()): FinalizeOutcome {
        when (j.state) {
            FileState.COMMITTED -> return j.finalName?.let { FinalizeOutcome.Committed(it) } ?: FinalizeOutcome.Failed("committed journal has no name")
            FileState.FAILED -> return FinalizeOutcome.Failed("file previously failed")
            FileState.FINALIZING, FileState.COPYING -> return recover(j, existingLibrary)
            FileState.RECEIVING, FileState.VERIFYING -> Unit
        }
        val part = partName(j.fileId)
        val size = storage.sizeOf(part) ?: return fail(j, "partial file $part is missing")
        if (size != j.sizeBytes) return fail(j, "partial file has $size bytes, expected ${j.sizeBytes}")
        if (storage.sha256Of(part) != j.fileSha256) return fail(j, "SHA-256 of the received file does not match the manifest")
        val desired = j.finalName ?: return fail(j, "no target file name")

        val before = storage.listNames()
        return when (val choice = FinalNames.choose(desired, before, existingLibrary, j.fileSha256)) {
            is FinalNames.Choice.Duplicate -> {
                storage.delete(part)
                journals.save(j.copy(state = FileState.COMMITTED, finalName = choice.existingName))
                FinalizeOutcome.DuplicateDiscarded
            }
            is FinalNames.Choice.Use -> {
                val finalizing = j.copy(state = FileState.FINALIZING, finalName = choice.name)
                journals.save(finalizing)
                storage.rename(part, choice.name) // the return value is deliberately not trusted; the listing decides
                verifyRenameAndCommit(finalizing, before)
            }
        }
    }

    /** Finishes or restarts a journal found after a crash or restart. */
    fun recover(j: FileJournal, existingLibrary: Map<String, String> = emptyMap()): FinalizeOutcome = when (j.state) {
        FileState.COMMITTED -> j.finalName?.let { FinalizeOutcome.Committed(it) } ?: FinalizeOutcome.Failed("committed journal has no name")
        FileState.FAILED -> FinalizeOutcome.Failed("file previously failed")
        FileState.COPYING -> FinalizeOutcome.Failed("a COPYING journal belongs to the staged finalizer")
        FileState.RECEIVING, FileState.VERIFYING -> finalize(j, existingLibrary)
        FileState.FINALIZING -> recoverFinalizing(j, existingLibrary)
    }

    private fun recoverFinalizing(j: FileJournal, existingLibrary: Map<String, String>): FinalizeOutcome {
        val chosen = j.finalName ?: return FinalizeOutcome.Failed("finalizing journal has no name")
        val part = partName(j.fileId)
        val names = storage.listNames()
        val partThere = part in names
        val finalGood = chosen in names && storage.sizeOf(chosen) == j.sizeBytes
        return when {
            finalGood && !partThere ->
                if (storage.sha256Of(chosen) == j.fileSha256) commitDone(j, chosen) else fail(j, "renamed file does not match the manifest hash")
            finalGood && partThere ->
                if (storage.sha256Of(chosen) == j.fileSha256) { storage.delete(part); commitDone(j, chosen) }
                else FinalizeOutcome.Failed("both $part and $chosen exist and $chosen does not match the manifest hash")
            partThere -> finalize(j.copy(state = FileState.VERIFYING), existingLibrary) // the rename never happened: restart at the hash check
            else -> FinalizeOutcome.Failed("neither $part nor $chosen was found")
        }
    }

    private fun verifyRenameAndCommit(finalizing: FileJournal, before: Set<String>): FinalizeOutcome {
        val part = partName(finalizing.fileId)
        val chosen = finalizing.finalName!!
        val after = storage.listNames()
        val actual: String? = when {
            part in after -> null // still there: the rename did not happen
            chosen in after && storage.sizeOf(chosen) == finalizing.sizeBytes -> chosen
            else -> (after - before).filter { storage.sizeOf(it) == finalizing.sizeBytes }.singleOrNull() // provider changed the name
        }
        return actual?.let { commitDone(finalizing, it) } ?: FinalizeOutcome.Failed("rename of $part could not be verified; the partial file was kept")
    }

    private fun commitDone(j: FileJournal, name: String): FinalizeOutcome {
        val done = j.copy(state = FileState.COMMITTED, finalName = name)
        commit.commit(done, name)
        journals.save(done)
        return FinalizeOutcome.Committed(name)
    }

    private fun fail(j: FileJournal, reason: String): FinalizeOutcome {
        journals.save(j.copy(state = FileState.FAILED))
        return FinalizeOutcome.Failed(reason)
    }
}
