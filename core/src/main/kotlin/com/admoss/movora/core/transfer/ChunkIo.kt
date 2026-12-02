package com.admoss.movora.core.transfer

import com.admoss.movora.core.cache.SourceIdentity

const val PROTOCOL_VERSION: Int = 1

/** Largest chunk the wire format allows: a frame is at most 9 MiB, so chunk data may be at most 8 MiB. */
const val MAX_CHUNK_BYTES: Int = 8 * 1024 * 1024

/** A file being sent. Implementations must be safe for concurrent positional reads. */
interface ChunkSource {
    fun length(): Long

    /** Reads up to [len] bytes at [offset] into buf[0 until n]. Returns exactly [len] unless the file ends first; -1 at end of file. */
    fun read(offset: Long, buf: ByteArray, len: Int): Int

    /** Cheap identity (size, modified time, head/tail fingerprint) used to validate cached hashes. */
    fun identity(): SourceIdentity
}

/** A file being received (the `.part` file). Writes at different offsets may arrive concurrently from several streams. */
interface ChunkSink {
    fun write(offset: Long, buf: ByteArray, len: Int)

    /** Makes everything written so far durable. A chunk is only recorded as complete after this returns. */
    fun flush()

    /** Reads back what was written, for the whole-file hash. Same contract as [ChunkSource.read]. */
    fun readBack(offset: Long, buf: ByteArray, len: Int): Int
}

interface TransferListener {
    fun onState(s: SessionState)
    fun onBytes(total: Long, done: Long)

    /** Every chunk of the file arrived, was verified, and the whole-file SHA-256 matched the manifest. */
    fun onFileVerified(fileId: String)

    /** The sender's copy changed while it was being sent; the file is not usable. */
    fun onFileChanged(fileId: String)

    fun onError(message: String)
}
