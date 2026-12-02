package com.admoss.movora.library

import com.admoss.movora.core.manifest.SidecarBuilder
import com.admoss.movora.core.manifest.TransferManifest
import com.admoss.movora.core.storage.CommitSink
import com.admoss.movora.core.transfer.FileJournal
import com.admoss.movora.data.saf.SafDocs

/**
 * Records each verified file by rewriting the affected series sidecars inside the chosen folder, so the series structure
 * is kept even if MOVORA is reinstalled mid-transfer. The database is brought up to date by a rescan afterwards.
 * Idempotent: committing the same file twice rewrites the same content.
 */
class LibraryCommitSink(
    private val docs: SafDocs,
    private val manifest: TransferManifest,
    private val sidecars: SidecarStore = SidecarStore(docs),
) : CommitSink {
    private val committed = LinkedHashMap<String, String>() // file id to its path relative to the MOVORA folder

    @Synchronized
    override fun commit(journal: FileJournal, actualName: String) {
        val file = manifest.files.firstOrNull { it.fileId == journal.fileId } ?: return
        val dir = file.relativePath.substringBeforeLast('/', "")
        committed[file.fileId] = if (dir.isEmpty()) actualName else "$dir/$actualName"

        for (series in manifest.series) {
            val uses = series.posterFileId == file.fileId || series.episodes.any { it.videoFileId == file.fileId || file.fileId in it.subtitleFileIds }
            if (!uses) continue
            val (built, files) = SidecarBuilder.build(series, manifest.files, committed) ?: continue
            val folder = SidecarBuilder.seriesFolder(series, manifest.files) ?: continue
            sidecars.write(docs.ensureDirs("MOVORA", folder), built, files)
        }
    }
}
