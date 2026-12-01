package com.admoss.movora.core.wire

/** Messages exchanged inside the TLS connection. Byte-array carriers compare by content. */
sealed interface Frame {
    /** [chunkSize] is chosen by the sender (0 when sent by the receiver). */
    data class Hello(val version: Int, val chunkSize: Int = 0) : Frame

    class AuthToken(val token: ByteArray) : Frame {
        override fun equals(other: Any?) = other is AuthToken && token.contentEquals(other.token)
        override fun hashCode() = token.contentHashCode()
        override fun toString() = "AuthToken(${token.size} bytes)"
    }

    class StreamJoin(val streamToken: ByteArray) : Frame {
        override fun equals(other: Any?) = other is StreamJoin && streamToken.contentEquals(other.streamToken)
        override fun hashCode() = streamToken.contentHashCode()
        override fun toString() = "StreamJoin(${streamToken.size} bytes)"
    }

    data class Manifest(val json: String) : Frame

    class Have(val fileId: String, val bitmap: ByteArray) : Frame {
        override fun equals(other: Any?) = other is Have && fileId == other.fileId && bitmap.contentEquals(other.bitmap)
        override fun hashCode() = 31 * fileId.hashCode() + bitmap.contentHashCode()
        override fun toString() = "Have($fileId, ${bitmap.size} bytes)"
    }

    data class ChunkTable(val fileId: String, val hashes: List<String>) : Frame

    class Chunk(val fileId: String, val index: Int, val data: ByteArray) : Frame {
        override fun equals(other: Any?) =
            other is Chunk && fileId == other.fileId && index == other.index && data.contentEquals(other.data)
        override fun hashCode() = (31 * fileId.hashCode() + index) * 31 + data.contentHashCode()
        override fun toString() = "Chunk($fileId, #$index, ${data.size} bytes)"
    }

    data class ChunkRequest(val fileId: String, val index: Int) : Frame
    data class FileDone(val fileId: String, val sha256: String) : Frame
    data class FileChanged(val fileId: String) : Frame
    object AllDone : Frame
    object Heartbeat : Frame
    data class Error(val code: String, val message: String) : Frame
}
