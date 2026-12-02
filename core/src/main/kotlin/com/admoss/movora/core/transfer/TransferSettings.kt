package com.admoss.movora.core.transfer

/** User-tunable transfer parameters. The defaults are starting points: the in-app benchmark decides what is best. */
object TransferSettings {
    const val DEFAULT_STREAMS: Int = 2
    const val MIN_STREAMS: Int = 1
    const val MAX_STREAMS: Int = 4

    const val DEFAULT_CHUNK_BYTES: Long = 4L * 1024 * 1024

    /** Chunk sizes the settings screen offers; all fit inside the wire format's frame limit. */
    val ALLOWED_CHUNK_BYTES: List<Long> = listOf(1L, 2L, 4L, 8L).map { it * 1024 * 1024 }

    fun clampStreams(n: Int): Int = n.coerceIn(MIN_STREAMS, MAX_STREAMS)

    /** The largest allowed chunk size that does not exceed [bytes], or the smallest one. */
    fun clampChunkSize(bytes: Long): Long = ALLOWED_CHUNK_BYTES.lastOrNull { it <= bytes } ?: ALLOWED_CHUNK_BYTES.first()
}
