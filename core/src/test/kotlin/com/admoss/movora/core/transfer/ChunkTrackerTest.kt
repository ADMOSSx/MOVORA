package com.admoss.movora.core.transfer

import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class ChunkTrackerTest {
    @Test fun bitmapRoundTripsForEdgeSizes() {
        for (n in listOf(0, 1, 7, 8, 9, 16, 17, 10240)) {
            val t = ChunkTracker(n)
            val rnd = Random(n)
            val done = (0 until n).filter { rnd.nextBoolean() }
            done.forEach { t.markComplete(it) }
            val back = ChunkTracker.fromBitmap(t.toBitmap(), n)
            assertEquals(t.missing(), back.missing(), "n=$n")
            assertEquals(done.size, back.completedCount, "n=$n")
        }
    }

    @Test fun missingListsExactlyTheIncompleteChunksInOrder() {
        val t = ChunkTracker(5)
        t.markComplete(1); t.markComplete(3)
        assertEquals(listOf(0, 2, 4), t.missing())
        assertFalse(t.isDone)
        listOf(0, 2, 4).forEach { t.markComplete(it) }
        assertTrue(t.isDone)
        assertEquals(emptyList(), t.missing())
    }

    @Test fun markingTwiceIsHarmless() {
        val t = ChunkTracker(3)
        t.markComplete(2); t.markComplete(2)
        assertEquals(1, t.completedCount)
    }

    @Test fun emptyTrackerIsImmediatelyDone() {
        assertTrue(ChunkTracker(0).isDone)
    }

    @Test fun outOfRangeIndexThrows() {
        val t = ChunkTracker(3)
        assertFailsWith<IndexOutOfBoundsException> { t.markComplete(3) }
        assertFailsWith<IndexOutOfBoundsException> { t.markComplete(-1) }
        assertFailsWith<IndexOutOfBoundsException> { t.isComplete(3) }
    }

    @Test fun bitmapLayoutIsLeastSignificantBitFirst() {
        val t = ChunkTracker(10)
        t.markComplete(0); t.markComplete(9)
        assertContentEquals(byteArrayOf(0b00000001, 0b00000010), t.toBitmap())
    }

    @Test fun fromBitmapRejectsWrongLengthAndStrayBits() {
        assertFailsWith<IllegalArgumentException> { ChunkTracker.fromBitmap(ByteArray(2), 3) }
        assertFailsWith<IllegalArgumentException> { ChunkTracker.fromBitmap(byteArrayOf(0b00001000), 3) }
    }
}
