package com.admoss.movora.core.chunk

const val DEFAULT_CHUNK_SIZE: Long = 4L * 1024 * 1024

data class ChunkRange(val index: Int, val offset: Long, val length: Int)

object ChunkPlanner {
    fun chunkCount(sizeBytes: Long, chunkSize: Long = DEFAULT_CHUNK_SIZE): Int {
        require(sizeBytes >= 0) { "size must not be negative" }
        require(chunkSize in 1..Int.MAX_VALUE.toLong()) { "chunk size must be between 1 and ${Int.MAX_VALUE}" }
        val count = sizeBytes / chunkSize + if (sizeBytes % chunkSize == 0L) 0 else 1
        require(count <= Int.MAX_VALUE) { "too many chunks: $count" }
        return count.toInt()
    }

    fun plan(sizeBytes: Long, chunkSize: Long = DEFAULT_CHUNK_SIZE): List<ChunkRange> {
        val count = chunkCount(sizeBytes, chunkSize)
        return List(count) { i ->
            val offset = i.toLong() * chunkSize
            ChunkRange(i, offset, minOf(chunkSize, sizeBytes - offset).toInt())
        }
    }
}
