package com.admoss.movora.core.chunk

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class ChunkPlannerTest {
    private val mib = 1024L * 1024

    @Test fun zeroByteFileHasNoChunks() {
        assertEquals(emptyList(), ChunkPlanner.plan(0))
        assertEquals(0, ChunkPlanner.chunkCount(0))
    }

    @Test fun oneByteFileIsOneShortChunk() {
        assertEquals(listOf(ChunkRange(0, 0, 1)), ChunkPlanner.plan(1))
    }

    @Test fun exactMultipleHasNoShortTail() {
        val c = ChunkPlanner.plan(8 * mib)
        assertEquals(listOf(ChunkRange(0, 0, 4 * mib.toInt()), ChunkRange(1, 4 * mib, 4 * mib.toInt())), c)
    }

    @Test fun oneByteOverMultipleAddsOneByteChunk() {
        val c = ChunkPlanner.plan(8 * mib + 1)
        assertEquals(3, c.size)
        assertEquals(ChunkRange(2, 8 * mib, 1), c.last())
    }

    @Test fun fileLargerThanFourGiBPlansWithLongOffsets() {
        val size = 5L * 1024 * mib + 3
        val c = ChunkPlanner.plan(size)
        assertEquals(1281, c.size)
        val last = c.last()
        assertEquals(size, last.offset + last.length)
        assertTrue(c.all { it.offset >= 0 && it.length > 0 })
        assertEquals(size, c.sumOf { it.length.toLong() })
    }

    @Test fun fortyGigabyteFileHas10240Chunks() {
        assertEquals(10240, ChunkPlanner.chunkCount(40L * 1024 * mib))
    }

    @Test fun customChunkSizeIsHonoured() {
        val c = ChunkPlanner.plan(3 * mib, chunkSize = mib)
        assertEquals(3, c.size)
        assertEquals(mib.toInt(), c[2].length)
    }

    @Test fun invalidArgumentsAreRejected() {
        assertFailsWith<IllegalArgumentException> { ChunkPlanner.plan(-1) }
        assertFailsWith<IllegalArgumentException> { ChunkPlanner.plan(10, chunkSize = 0) }
        assertFailsWith<IllegalArgumentException> { ChunkPlanner.plan(10, chunkSize = Int.MAX_VALUE.toLong() + 1) }
    }

    @Test fun chunkCountBeyondIntRangeIsRejected() {
        assertFailsWith<IllegalArgumentException> { ChunkPlanner.chunkCount(Long.MAX_VALUE, chunkSize = 1) }
    }
}
