package com.admoss.movora.sharing

import android.net.Uri
import com.admoss.movora.core.cache.CachedHash
import com.admoss.movora.core.cache.SourceIdentity
import com.admoss.movora.data.MovoraDatabase
import com.admoss.movora.data.entities.FileHashCacheEntity
import kotlinx.coroutines.runBlocking

/**
 * Persists computed hashes. Entries are only ever *candidates*: the engine validates them against the file's current
 * identity (core's HashCacheRules) and re-hashes every chunk it sends, so a stale entry can never cause a bad transfer.
 */
class HashCacheStore(private val db: MovoraDatabase) {
    /** Blocking lookup for the sender thread. */
    fun cached(uri: Uri): CachedHash? = runBlocking { db.hashCacheDao().get(uri.toString())?.toCached() }

    suspend fun put(entry: CachedHash) = db.hashCacheDao().upsert(entry.toEntity())

    suspend fun remove(uri: Uri) = db.hashCacheDao().delete(uri.toString())

    private fun FileHashCacheEntity.toCached() = CachedHash(
        SourceIdentity(uri, sizeBytes, lastModifiedMs, headTailFingerprint), chunkSize, algorithmVersion, fileSha256,
        if (chunkSha256Lines.isEmpty()) emptyList() else chunkSha256Lines.split('\n'),
    )

    private fun CachedHash.toEntity() = FileHashCacheEntity(
        identity.uri, identity.sizeBytes, identity.lastModifiedMs, identity.headTailFingerprint, chunkSize, algorithmVersion,
        fileSha256, chunkSha256.joinToString("\n"),
    )
}
