package com.admoss.movora.data.saf

import android.content.Context
import android.net.Uri
import android.system.Os
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.storage.CommitSink
import com.admoss.movora.core.storage.FinalizationMachine
import com.admoss.movora.core.storage.FinalizeOutcome
import com.admoss.movora.core.storage.JournalStore
import com.admoss.movora.core.storage.StagedFinalizer
import com.admoss.movora.core.storage.StorageMode
import com.admoss.movora.core.transfer.ChunkSink
import com.admoss.movora.core.transfer.FileJournal
import java.io.File
import java.io.IOException

/**
 * Where received files go: `<chosen folder>/MOVORA/<relative path>`, with partial files and journals under
 * `MOVORA/.movora/incoming/<session>/`. DIRECT mode writes `<fileId>.part` beside the final location; STAGED mode writes it
 * in app-private storage and copies it in after verification. Blocking; untested until run on a device.
 */
class ReceiveStorage(
    context: Context,
    treeUri: Uri,
    val mode: StorageMode,
    private val stagingRoot: File,
) {
    val docs = SafDocs(context, treeUri)

    init {
        require(mode != StorageMode.REJECTED) { "a rejected folder cannot receive files" }
    }

    private fun destinationDir(file: ManifestFile): String =
        docs.ensureDirs("MOVORA", *file.relativePath.split('/').dropLast(1).toTypedArray())

    private fun stagingDir(sessionId: String): File = File(stagingRoot, sessionId).also { it.mkdirs() }

    fun journalStore(sessionId: String): SafJournalStore =
        SafJournalStore(docs, docs.ensureDirs("MOVORA", ".movora", "incoming", sessionId))

    fun sinkFactory(sessionId: String): (ManifestFile) -> ChunkSink = { file -> openSink(sessionId, file) }

    private fun openSink(sessionId: String, file: ManifestFile): ChunkSink {
        val partName = FinalizationMachine.partName(file.fileId)
        if (mode == StorageMode.STAGED) return ChannelSink.forFile(File(stagingDir(sessionId), partName), file.sizeBytes)

        val dirId = destinationDir(file)
        val existing = docs.find(dirId, partName)
        val docId = existing?.docId ?: docs.createFile(dirId, partName) ?: throw IOException("could not create $partName")
        val pfd = docs.openFd(docId, "rw")
        if (existing?.size != file.sizeBytes) {
            try {
                Os.ftruncate(pfd.fileDescriptor, file.sizeBytes) // best effort pre-allocation; a resumed file of the right size is kept
            } catch (e: Exception) {
                // writes at offsets still extend the file
            }
        }
        return ChannelSink.forPfd(pfd)
    }

    /** Finalizes a verified file; the returned function picks DIRECT or STAGED behaviour for [mode]. */
    fun finalizer(sessionId: String, file: ManifestFile, journals: JournalStore, commit: CommitSink): (FileJournal, Map<String, String>) -> FinalizeOutcome {
        val destination = SafFolder(docs, destinationDir(file))
        if (mode == StorageMode.DIRECT) {
            val machine = FinalizationMachine(destination, journals, commit)
            return { journal, library -> machine.finalize(journal, library) }
        }
        val staged = StagedFinalizer(FileFolder(stagingDir(sessionId)), destination, journals, commit)
        return { journal, library -> staged.finalize(journal, library) }
    }
}
