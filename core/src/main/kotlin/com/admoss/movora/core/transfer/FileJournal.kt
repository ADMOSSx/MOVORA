package com.admoss.movora.core.transfer

import com.admoss.movora.core.chunk.ChunkPlanner
import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.manifest.ManifestJson
import com.admoss.movora.core.manifest.MiniJson

enum class FileState { RECEIVING, VERIFYING, FINALIZING, COPYING, COMMITTED, FAILED }

/** Durable per-file receive state; the completed bitmap only ever contains chunks already flushed to storage. */
data class FileJournal(
    val fileId: String,
    val sizeBytes: Long,
    val fileSha256: String,
    val chunkSize: Long,
    val chunkSha256: List<String>,
    val completedBitmap: ByteArray,
    val state: FileState,
    val finalName: String?,
    val sourceIdentityKey: String,
) {
    override fun equals(other: Any?) = other is FileJournal && fileId == other.fileId && sizeBytes == other.sizeBytes &&
        fileSha256 == other.fileSha256 && chunkSize == other.chunkSize && chunkSha256 == other.chunkSha256 &&
        completedBitmap.contentEquals(other.completedBitmap) && state == other.state && finalName == other.finalName &&
        sourceIdentityKey == other.sourceIdentityKey

    override fun hashCode() = listOf(fileId, sizeBytes, fileSha256, chunkSize, chunkSha256, completedBitmap.contentHashCode(), state, finalName, sourceIdentityKey).hashCode()
}

class CorruptJournalException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Journal text carries a SHA-256 over its body so any damage, however small, is detected on load. */
object JournalJson {
    private const val VERSION = 1L
    private val hex64 = Regex("^[0-9a-f]{64}$")

    fun encode(j: FileJournal): String {
        val body = MiniJson.write(
            linkedMapOf(
                "fileId" to j.fileId, "sizeBytes" to j.sizeBytes, "fileSha256" to j.fileSha256,
                "chunkSize" to j.chunkSize, "chunkSha256" to j.chunkSha256,
                "completedBitmap" to Sha256.toHex(j.completedBitmap), "state" to j.state.name,
                "finalName" to j.finalName, "sourceIdentityKey" to j.sourceIdentityKey,
            ),
        )
        return MiniJson.write(linkedMapOf("v" to VERSION, "body" to body, "sha256" to Sha256.hex(body.toByteArray(Charsets.UTF_8))))
    }

    fun decode(text: String): FileJournal {
        try {
            with(ManifestJson) {
                val outer = asMap(MiniJson.parse(text), "journal")
                if (outer.long("v") != VERSION) throw CorruptJournalException("unsupported journal version")
                val bodyText = outer.str("body")
                if (outer.str("sha256") != Sha256.hex(bodyText.toByteArray(Charsets.UTF_8))) throw CorruptJournalException("journal checksum mismatch")
                val b = asMap(MiniJson.parse(bodyText), "journal body")
                val journal = FileJournal(
                    fileId = b.str("fileId"), sizeBytes = b.long("sizeBytes"), fileSha256 = b.str("fileSha256"),
                    chunkSize = b.long("chunkSize"), chunkSha256 = b.strList("chunkSha256"),
                    completedBitmap = fromHex(b.str("completedBitmap")),
                    state = FileState.valueOf(b.str("state")), finalName = b.optStr("finalName"),
                    sourceIdentityKey = b.str("sourceIdentityKey"),
                )
                validate(journal)
                return journal
            }
        } catch (e: CorruptJournalException) {
            throw e
        } catch (e: Exception) {
            throw CorruptJournalException("journal is damaged: ${e.message}", e)
        }
    }

    private fun validate(j: FileJournal) {
        if (!hex64.matches(j.fileSha256) || !j.chunkSha256.all { hex64.matches(it) }) throw CorruptJournalException("bad hash in journal")
        val expected = ChunkPlanner.chunkCount(j.sizeBytes, j.chunkSize)
        if (j.chunkSha256.size != expected) throw CorruptJournalException("chunk table has ${j.chunkSha256.size} entries, expected $expected")
        ChunkTracker.fromBitmap(j.completedBitmap, expected)
    }

    private fun fromHex(s: String): ByteArray {
        require(s.length % 2 == 0) { "odd hex length" }
        return ByteArray(s.length / 2) { i -> s.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
    }
}
