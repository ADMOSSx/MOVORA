package com.admoss.movora.core.cache

import com.admoss.movora.core.chunk.ChunkPlanner
import com.admoss.movora.core.chunk.Sha256

/** Bump when the hashing scheme changes; every older cache entry then becomes invalid. */
const val HASH_ALGORITHM_VERSION: Int = 1

/** How many bytes are sampled from each end of a file for the cheap fingerprint. */
const val FINGERPRINT_SAMPLE_BYTES: Int = 64 * 1024

/** What we can cheaply learn about a source file without reading all of it. */
data class SourceIdentity(
    val uri: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val headTailFingerprint: String,
)

data class CachedHash(
    val identity: SourceIdentity,
    val chunkSize: Long,
    val algorithmVersion: Int,
    val fileSha256: String,
    val chunkSha256: List<String>,
)

sealed interface ChunkCheck {
    object Match : ChunkCheck
    data class SourceChanged(val index: Int) : ChunkCheck
}

/**
 * A cached hash is never trusted blindly: it is valid only while every identity field still matches,
 * and the sender additionally re-hashes each chunk it sends and compares it with the cached table.
 */
object HashCacheRules {
    private val hex64 = Regex("^[0-9a-f]{64}$")

    fun isValid(entry: CachedHash, current: SourceIdentity, chunkSize: Long): Boolean {
        if (entry.algorithmVersion != HASH_ALGORITHM_VERSION) return false
        if (entry.chunkSize != chunkSize) return false
        if (entry.identity != current) return false
        if (!hex64.matches(entry.fileSha256)) return false
        val expectedChunks = try { ChunkPlanner.chunkCount(current.sizeBytes, chunkSize) } catch (e: IllegalArgumentException) { return false }
        if (entry.chunkSha256.size != expectedChunks) return false
        return entry.chunkSha256.all { hex64.matches(it) }
    }

    /** SHA-256 over the first sample followed by the last sample (callers pass up to [FINGERPRINT_SAMPLE_BYTES] each). */
    fun fingerprint(first64KiB: ByteArray, last64KiB: ByteArray): String = Sha256.hex(first64KiB + last64KiB)

    fun checkChunk(table: List<String>, index: Int, actualHex: String): ChunkCheck =
        if (index in table.indices && table[index] == actualHex) ChunkCheck.Match else ChunkCheck.SourceChanged(index)
}
