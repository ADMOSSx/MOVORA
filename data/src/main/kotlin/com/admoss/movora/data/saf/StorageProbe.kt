package com.admoss.movora.data.saf

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.admoss.movora.core.storage.CollisionBehavior
import com.admoss.movora.core.storage.ProbeObservations

/**
 * Observes what the chosen folder's provider really supports (spec 8.5). It only collects facts; core's
 * ProbeEvaluator decides DIRECT, STAGED or REJECTED. Works in `MOVORA/.movora/probe/` and always cleans up.
 * Blocking: call from a worker thread. Untested until run on a device.
 */
class StorageProbe(private val context: Context) {
    fun run(treeUri: Uri): ProbeObservations {
        val docs = SafDocs(context, treeUri)
        val dir = try {
            docs.ensureDirs("MOVORA", ".movora", "probe")
        } catch (e: Exception) {
            return FAILED
        }
        sweep(docs, dir)
        return try {
            observe(docs, dir)
        } catch (e: Exception) {
            FAILED
        } finally {
            sweep(docs, dir)
        }
    }

    private fun observe(docs: SafDocs, dir: String): ProbeObservations {
        val partId = docs.createFile(dir, "probe.part") ?: return FAILED
        val created = docs.entry(partId)
        val nameKept = created?.name == "probe.part"
        val flagRename = created?.supports(DocumentsContract.Document.FLAG_SUPPORTS_RENAME) == true

        // Sequential write and read-back, then a write at a distant offset (fails on non-seekable providers).
        val payload = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        var canWriteBack = false
        var randomAccessOk = false
        try {
            ChannelSink.forPfd(docs.openFd(partId, "rw")).use { sink ->
                sink.write(0, payload, payload.size)
                sink.flush()
                val back = ByteArray(payload.size)
                canWriteBack = sink.readBack(0, back, back.size) == back.size && back.contentEquals(payload)
                sink.write(RANDOM_OFFSET, payload, payload.size)
                sink.flush()
                val far = ByteArray(payload.size)
                randomAccessOk = sink.readBack(RANDOM_OFFSET, far, far.size) == far.size && far.contentEquals(payload)
            }
        } catch (e: Exception) {
            // flags stay false
        }

        val sizeBefore = docs.entry(partId)?.size ?: -1L
        var renameOk = false
        var verified = false
        try {
            renameOk = docs.rename(partId, "probe.mkv") != null
        } catch (e: Exception) {
            renameOk = false
        }
        val afterRename = docs.list(dir)
        val renamed = afterRename.firstOrNull { it.name == "probe.mkv" }
        verified = renamed != null && afterRename.none { it.name == "probe.part" } && (sizeBefore < 0 || renamed.size == sizeBefore)

        val collision = if (verified) collisionBehaviour(docs, dir, renamed!!.size) else CollisionBehavior.UNKNOWN

        sweep(docs, dir)
        val canDelete = docs.list(dir).isEmpty()
        return ProbeObservations(
            canCreate = true, canWriteBack = canWriteBack, canDelete = canDelete, flagRename = flagRename,
            nameKept = nameKept, randomAccessOk = randomAccessOk, renameOk = renameOk,
            renameVerifiedByListing = verified, collision = collision,
        )
    }

    /** Renames a second file onto an existing name to see whether the provider fails, renames or overwrites. */
    private fun collisionBehaviour(docs: SafDocs, dir: String, existingSize: Long): CollisionBehavior {
        return try {
            val second = docs.createFile(dir, "probe2.part") ?: return CollisionBehavior.UNKNOWN
            ChannelSink.forPfd(docs.openFd(second, "rw")).use { it.write(0, byteArrayOf(9, 9, 9), 3); it.flush() }
            runCatching { docs.rename(second, "probe.mkv") }
            val names = docs.list(dir)
            val target = names.firstOrNull { it.name == "probe.mkv" }
            when {
                names.any { it.name == "probe2.part" } -> CollisionBehavior.FAILS
                target != null && target.size != existingSize && names.size == 1 -> CollisionBehavior.OVERWRITES
                names.size >= 2 && names.any { it.name != "probe.mkv" } -> CollisionBehavior.AUTO_RENAMES
                else -> CollisionBehavior.UNKNOWN
            }
        } catch (e: Exception) {
            CollisionBehavior.UNKNOWN
        }
    }

    private fun sweep(docs: SafDocs, dir: String) {
        runCatching { docs.list(dir).forEach { docs.delete(it.docId) } }
    }

    private companion object {
        const val RANDOM_OFFSET = 4096L
        val FAILED = ProbeObservations(
            canCreate = false, canWriteBack = false, canDelete = false, flagRename = false, nameKept = false,
            randomAccessOk = false, renameOk = false, renameVerifiedByListing = false, collision = CollisionBehavior.UNKNOWN,
        )
    }
}
