package com.admoss.movora.sharing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.admoss.movora.core.cache.CachedHash
import com.admoss.movora.core.cache.HASH_ALGORITHM_VERSION
import com.admoss.movora.core.cache.HashCacheRules
import com.admoss.movora.core.chunk.ChunkPlanner
import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.data.saf.ChannelSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Computes the SHA-256 of a file and of each chunk, reusing the cache only while the file's identity is unchanged
 * (size, modified time, head/tail fingerprint). A file that changes while it is being hashed is rejected, never cached.
 */
class FileHasher(private val context: Context, private val store: HashCacheStore) {
    suspend fun hash(uri: Uri, chunkSize: Long, onBytes: (Long) -> Unit = {}): CachedHash = withContext(Dispatchers.IO) {
        ChannelSource.open(context, uri).use { src ->
            val identity = src.identity()
            store.cached(uri)?.takeIf { HashCacheRules.isValid(it, identity, chunkSize) }?.let {
                onBytes(identity.sizeBytes)
                return@withContext it
            }
            val buffer = ByteArray(chunkSize.toInt())
            val whole = Sha256.newDigest()
            val table = ArrayList<String>()
            for (r in ChunkPlanner.plan(identity.sizeBytes, chunkSize)) {
                currentCoroutineContext().ensureActive()
                if (src.read(r.offset, buffer, r.length) != r.length) throw IOException("The file ended earlier than expected: $uri")
                whole.update(buffer, 0, r.length)
                table += Sha256.hex(buffer, 0, r.length)
                onBytes(r.length.toLong())
            }
            if (src.identity() != identity) throw IOException("The file changed while it was being prepared. Try again.")
            CachedHash(identity, chunkSize, HASH_ALGORITHM_VERSION, Sha256.toHex(whole.digest()), table).also { store.put(it) }
        }
    }

    /** The file's display name as the provider reports it (for example "S01E01.en.srt"). */
    fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        } ?: (uri.lastPathSegment?.substringAfterLast('/') ?: "file")
}
