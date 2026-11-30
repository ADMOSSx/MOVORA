package com.admoss.movora.core.cache

import com.admoss.movora.core.chunk.Sha256
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class HashCacheRulesTest {
    private val mib = 1024L * 1024
    private val chunk = 4 * mib
    private val identity = SourceIdentity("content://tree/doc1", 10 * mib, 1_700_000_000_000, "fp-1")
    private val hash64 = "a".repeat(64)

    private fun entry(
        id: SourceIdentity = identity, chunkSize: Long = chunk, version: Int = HASH_ALGORITHM_VERSION,
        fileHash: String = hash64, table: List<String> = List(3) { hash64 },
    ) = CachedHash(id, chunkSize, version, fileHash, table)

    @Test fun identicalIdentityIsValid() {
        assertTrue(HashCacheRules.isValid(entry(), identity, chunk))
    }

    @Test fun changedSizeInvalidates() {
        assertFalse(HashCacheRules.isValid(entry(), identity.copy(sizeBytes = identity.sizeBytes + 1), chunk))
    }

    @Test fun changedModifiedTimeInvalidates() {
        assertFalse(HashCacheRules.isValid(entry(), identity.copy(lastModifiedMs = identity.lastModifiedMs + 1), chunk))
    }

    @Test fun sameSizeAndTimeButDifferentFingerprintInvalidates() {
        assertFalse(HashCacheRules.isValid(entry(), identity.copy(headTailFingerprint = "fp-2"), chunk))
    }

    @Test fun differentSourceUriInvalidates() {
        assertFalse(HashCacheRules.isValid(entry(), identity.copy(uri = "content://tree/doc2"), chunk))
    }

    @Test fun differentChunkSizeInvalidates() {
        assertFalse(HashCacheRules.isValid(entry(), identity, 1 * mib))
        assertFalse(HashCacheRules.isValid(entry(chunkSize = 1 * mib), identity, chunk))
    }

    @Test fun differentAlgorithmVersionInvalidates() {
        assertFalse(HashCacheRules.isValid(entry(version = HASH_ALGORITHM_VERSION - 1), identity, chunk))
    }

    @Test fun corruptCacheEntryIsInvalid() {
        assertFalse(HashCacheRules.isValid(entry(table = List(2) { hash64 }), identity, chunk), "chunk table too short")
        assertFalse(HashCacheRules.isValid(entry(fileHash = "xyz"), identity, chunk), "bad file hash")
        assertFalse(HashCacheRules.isValid(entry(table = listOf(hash64, "nope", hash64)), identity, chunk), "bad chunk hash")
    }

    @Test fun emptyFileWithEmptyTableIsValid() {
        val empty = identity.copy(sizeBytes = 0)
        assertTrue(HashCacheRules.isValid(entry(id = empty, table = emptyList()), empty, chunk))
    }

    @Test fun fingerprintIsSha256OfFirstThenLastSample() {
        val first = ByteArray(10) { 1 }; val last = ByteArray(10) { 2 }
        assertEquals(Sha256.hex(first + last), HashCacheRules.fingerprint(first, last))
    }

    @Test fun fingerprintChangesWhenEitherEndChanges() {
        val first = ByteArray(10) { 1 }; val last = ByteArray(10) { 2 }
        val base = HashCacheRules.fingerprint(first, last)
        assertNotEquals(base, HashCacheRules.fingerprint(first, last.copyOf().also { it[9] = 9 }))
        assertNotEquals(base, HashCacheRules.fingerprint(first.copyOf().also { it[0] = 9 }, last))
    }

    @Test fun sampleSizeIs64KiB() {
        assertEquals(64 * 1024, FINGERPRINT_SAMPLE_BYTES)
    }

    @Test fun checkChunkMatchesOrReportsTheChangedIndex() {
        val table = listOf("a".repeat(64), "b".repeat(64), "c".repeat(64), "d".repeat(64))
        assertEquals(ChunkCheck.Match, HashCacheRules.checkChunk(table, 2, "c".repeat(64)))
        assertEquals(ChunkCheck.SourceChanged(3), HashCacheRules.checkChunk(table, 3, "e".repeat(64)))
    }

    @Test fun checkChunkBeyondTheTableCountsAsChanged() {
        assertEquals(ChunkCheck.SourceChanged(5), HashCacheRules.checkChunk(listOf(hash64), 5, hash64))
    }
}
