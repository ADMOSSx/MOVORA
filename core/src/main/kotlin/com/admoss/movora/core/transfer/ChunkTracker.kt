package com.admoss.movora.core.transfer

import java.util.BitSet

/** Tracks which chunks of one file are complete. Thread-safe: several streams mark chunks concurrently. */
class ChunkTracker(val chunkCount: Int) {
    init {
        require(chunkCount >= 0) { "chunk count must not be negative" }
    }

    private val bits = BitSet(chunkCount)

    @Synchronized fun markComplete(index: Int) {
        check(index)
        bits.set(index)
    }

    @Synchronized fun isComplete(index: Int): Boolean {
        check(index)
        return bits[index]
    }

    @Synchronized fun missing(): List<Int> = (0 until chunkCount).filter { !bits[it] }

    val completedCount: Int get() = synchronized(this) { bits.cardinality() }

    val isDone: Boolean get() = completedCount == chunkCount

    /** Bit i of the bitmap is bit (i % 8), least significant first, of byte (i / 8). */
    @Synchronized fun toBitmap(): ByteArray {
        val out = ByteArray(bitmapSize(chunkCount))
        var i = bits.nextSetBit(0)
        while (i >= 0) {
            out[i / 8] = (out[i / 8].toInt() or (1 shl (i % 8))).toByte()
            i = bits.nextSetBit(i + 1)
        }
        return out
    }

    private fun check(index: Int) {
        if (index < 0 || index >= chunkCount) throw IndexOutOfBoundsException("chunk $index of $chunkCount")
    }

    companion object {
        fun bitmapSize(chunkCount: Int): Int = (chunkCount + 7) / 8

        fun fromBitmap(bytes: ByteArray, chunkCount: Int): ChunkTracker {
            require(bytes.size == bitmapSize(chunkCount)) { "bitmap has ${bytes.size} bytes, expected ${bitmapSize(chunkCount)}" }
            val t = ChunkTracker(chunkCount)
            for (byteIndex in bytes.indices) {
                for (bit in 0 until 8) {
                    if ((bytes[byteIndex].toInt() shr bit) and 1 == 1) {
                        val chunk = byteIndex * 8 + bit
                        require(chunk < chunkCount) { "bitmap has a bit set beyond the last chunk" }
                        t.markComplete(chunk)
                    }
                }
            }
            return t
        }
    }
}
