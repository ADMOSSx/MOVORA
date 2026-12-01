package com.admoss.movora.core.wire

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.ProtocolException
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.UTF_8

/**
 * Wire format: [int32 length][uint8 type][payload]. length counts the type byte plus the payload.
 * Callers should wrap sockets in a buffered stream; a chunk's data is written straight from its array.
 */
object FrameCodec {
    const val MAX_FRAME_BYTES: Int = 9 * 1024 * 1024

    const val TYPE_HELLO = 1
    const val TYPE_AUTH_TOKEN = 2
    const val TYPE_STREAM_JOIN = 3
    const val TYPE_MANIFEST = 4
    const val TYPE_HAVE = 5
    const val TYPE_CHUNK_TABLE = 6
    const val TYPE_CHUNK = 7
    const val TYPE_CHUNK_REQUEST = 8
    const val TYPE_FILE_DONE = 9
    const val TYPE_FILE_CHANGED = 10
    const val TYPE_ALL_DONE = 11
    const val TYPE_HEARTBEAT = 12
    const val TYPE_ERROR = 13

    private class Encoded(val type: Int, val head: ByteArray, val body: ByteArray? = null)

    fun write(out: OutputStream, frame: Frame) {
        val e = encode(frame)
        val length = 1L + e.head.size + (e.body?.size ?: 0)
        require(length <= MAX_FRAME_BYTES) { "frame of $length bytes exceeds the $MAX_FRAME_BYTES byte limit" }
        out.write(ByteBuffer.allocate(5 + e.head.size).putInt(length.toInt()).put(e.type.toByte()).put(e.head).array())
        e.body?.let { out.write(it) }
        out.flush()
    }

    fun read(input: InputStream): Frame {
        val lengthBytes = ByteArray(4)
        readFully(input, lengthBytes)
        val length = ByteBuffer.wrap(lengthBytes).int
        // Validate before reading or allocating anything else.
        if (length < 1 || length > MAX_FRAME_BYTES) throw ProtocolException("bad frame length $length")
        val body = ByteArray(length)
        readFully(input, body)
        val type = body[0].toInt() and 0xff
        return try {
            decode(type, ByteBuffer.wrap(body, 1, length - 1).slice())
        } catch (e: BufferUnderflowException) {
            throw ProtocolException("frame payload is truncated")
        }
    }

    private fun readFully(input: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) throw EOFException("stream ended inside a frame")
            off += n
        }
    }

    private fun encode(f: Frame): Encoded = when (f) {
        is Frame.Hello -> Encoded(TYPE_HELLO, head { writeInt(f.version); writeInt(f.chunkSize) })
        is Frame.AuthToken -> Encoded(TYPE_AUTH_TOKEN, head { bytes(f.token) })
        is Frame.StreamJoin -> Encoded(TYPE_STREAM_JOIN, head { bytes(f.streamToken) })
        is Frame.Manifest -> Encoded(TYPE_MANIFEST, head { str(f.json) })
        is Frame.Have -> Encoded(TYPE_HAVE, head { str(f.fileId); bytes(f.bitmap) })
        is Frame.ChunkTable -> Encoded(TYPE_CHUNK_TABLE, head { str(f.fileId); writeInt(f.hashes.size); f.hashes.forEach { str(it) } })
        is Frame.Chunk -> Encoded(TYPE_CHUNK, head { str(f.fileId); writeInt(f.index); writeInt(f.data.size) }, f.data)
        is Frame.ChunkRequest -> Encoded(TYPE_CHUNK_REQUEST, head { str(f.fileId); writeInt(f.index) })
        is Frame.FileDone -> Encoded(TYPE_FILE_DONE, head { str(f.fileId); str(f.sha256) })
        is Frame.FileChanged -> Encoded(TYPE_FILE_CHANGED, head { str(f.fileId) })
        Frame.AllDone -> Encoded(TYPE_ALL_DONE, ByteArray(0))
        Frame.Heartbeat -> Encoded(TYPE_HEARTBEAT, ByteArray(0))
        is Frame.Error -> Encoded(TYPE_ERROR, head { str(f.code); str(f.message) })
    }

    private inline fun head(block: DataOutputStream.() -> Unit): ByteArray {
        val bos = ByteArrayOutputStream()
        DataOutputStream(bos).block()
        return bos.toByteArray()
    }

    private fun DataOutputStream.str(s: String) = bytes(s.toByteArray(UTF_8))
    private fun DataOutputStream.bytes(b: ByteArray) { writeInt(b.size); write(b) }

    private fun decode(type: Int, b: ByteBuffer): Frame {
        val frame: Frame = when (type) {
            TYPE_HELLO -> Frame.Hello(b.int, b.int)
            TYPE_AUTH_TOKEN -> Frame.AuthToken(b.bytes())
            TYPE_STREAM_JOIN -> Frame.StreamJoin(b.bytes())
            TYPE_MANIFEST -> Frame.Manifest(b.str())
            TYPE_HAVE -> Frame.Have(b.str(), b.bytes())
            TYPE_CHUNK_TABLE -> {
                val id = b.str()
                val count = b.int
                if (count < 0 || count > b.remaining() / 4) throw ProtocolException("bad hash count $count")
                Frame.ChunkTable(id, List(count) { b.str() })
            }
            TYPE_CHUNK -> {
                val id = b.str()
                val index = b.int
                if (index < 0) throw ProtocolException("negative chunk index")
                Frame.Chunk(id, index, b.bytes())
            }
            TYPE_CHUNK_REQUEST -> Frame.ChunkRequest(b.str(), b.int)
            TYPE_FILE_DONE -> Frame.FileDone(b.str(), b.str())
            TYPE_FILE_CHANGED -> Frame.FileChanged(b.str())
            TYPE_ALL_DONE -> Frame.AllDone
            TYPE_HEARTBEAT -> Frame.Heartbeat
            TYPE_ERROR -> Frame.Error(b.str(), b.str())
            else -> throw ProtocolException("unknown frame type $type")
        }
        if (b.hasRemaining()) throw ProtocolException("unexpected trailing bytes in frame type $type")
        return frame
    }

    private fun ByteBuffer.bytes(): ByteArray {
        val n = int
        if (n < 0 || n > remaining()) throw ProtocolException("length $n exceeds the frame payload")
        return ByteArray(n).also { get(it) }
    }

    private fun ByteBuffer.str(): String = String(bytes(), UTF_8)
}
