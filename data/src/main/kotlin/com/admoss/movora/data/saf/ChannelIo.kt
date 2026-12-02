package com.admoss.movora.data.saf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.admoss.movora.core.cache.HashCacheRules
import com.admoss.movora.core.cache.SourceIdentity
import com.admoss.movora.core.cache.FINGERPRINT_SAMPLE_BYTES
import com.admoss.movora.core.transfer.ChunkSink
import com.admoss.movora.core.transfer.ChunkSource
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

private fun FileChannel.readFully(offset: Long, buf: ByteArray, len: Int): Int {
    val bb = ByteBuffer.wrap(buf, 0, len)
    var pos = offset
    var total = 0
    while (bb.hasRemaining()) {
        val n = read(bb, pos)
        if (n < 0) break
        pos += n
        total += n
    }
    return if (total == 0 && len > 0) -1 else total
}

/** The `.part` file being received. Positional channel I/O is thread-safe, so several streams can write concurrently. */
class ChannelSink(
    private val writer: FileChannel,
    private val reader: FileChannel,
    private val owner: Closeable,
) : ChunkSink, Closeable {
    override fun write(offset: Long, buf: ByteArray, len: Int) {
        val bb = ByteBuffer.wrap(buf, 0, len)
        var pos = offset
        while (bb.hasRemaining()) pos += writer.write(bb, pos)
    }

    override fun flush() {
        writer.force(false)
    }

    override fun readBack(offset: Long, buf: ByteArray, len: Int): Int = reader.readFully(offset, buf, len)

    override fun close() {
        runCatching { writer.close() }
        runCatching { reader.close() }
        runCatching { owner.close() }
    }

    companion object {
        /** A read-write descriptor from a SAF provider. The channels do not own the descriptor; closing the sink closes it. */
        fun forPfd(pfd: ParcelFileDescriptor): ChannelSink =
            ChannelSink(FileOutputStream(pfd.fileDescriptor).channel, FileInputStream(pfd.fileDescriptor).channel, pfd)

        /** A staging file in app-private storage, sized up front (an existing file of the right size keeps its data). */
        fun forFile(file: File, sizeBytes: Long): ChannelSink {
            file.parentFile?.mkdirs()
            val raf = RandomAccessFile(file, "rw")
            if (raf.length() != sizeBytes) raf.setLength(sizeBytes)
            return ChannelSink(raf.channel, raf.channel, raf)
        }
    }
}

/** A file being sent, read through a positional channel. */
class ChannelSource(
    private val channel: FileChannel,
    private val uriString: String,
    private val lastModifiedMs: Long,
    private val owner: Closeable,
) : ChunkSource, Closeable {
    override fun length(): Long = channel.size()

    override fun read(offset: Long, buf: ByteArray, len: Int): Int = channel.readFully(offset, buf, len)

    override fun identity(): SourceIdentity {
        val size = channel.size()
        val sample = minOf(FINGERPRINT_SAMPLE_BYTES.toLong(), size).toInt()
        val first = ByteArray(sample)
        val last = ByteArray(sample)
        if (sample > 0) {
            channel.readFully(0, first, sample)
            channel.readFully(size - sample, last, sample)
        }
        return SourceIdentity(uriString, size, lastModifiedMs, HashCacheRules.fingerprint(first, last))
    }

    override fun close() {
        runCatching { channel.close() }
        runCatching { owner.close() }
    }

    companion object {
        fun open(context: Context, uri: Uri): ChannelSource {
            val resolver = context.contentResolver
            val pfd = resolver.openFileDescriptor(uri, "r") ?: throw IOException("could not open $uri")
            val modified = resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
            } ?: 0L
            return ChannelSource(FileInputStream(pfd.fileDescriptor).channel, uri.toString(), modified, pfd)
        }
    }
}
