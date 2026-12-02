package com.admoss.movora.core.transfer

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class TransferSettingsTest {
    private val mib = 1024 * 1024

    @Test fun streamCountIsKeptBetweenOneAndFour() {
        assertEquals(1, TransferSettings.clampStreams(0))
        assertEquals(1, TransferSettings.clampStreams(-3))
        assertEquals(3, TransferSettings.clampStreams(3))
        assertEquals(4, TransferSettings.clampStreams(9))
    }

    @Test fun chunkSizeSnapsDownToTheLargestAllowedSizeNotAboveIt() {
        assertEquals((1 * mib).toLong(), TransferSettings.clampChunkSize(100))
        assertEquals((2 * mib).toLong(), TransferSettings.clampChunkSize(3L * mib))
        assertEquals((4 * mib).toLong(), TransferSettings.clampChunkSize(4L * mib))
        assertEquals((4 * mib).toLong(), TransferSettings.clampChunkSize(7L * mib))
        assertEquals((8 * mib).toLong(), TransferSettings.clampChunkSize(100L * mib))
    }

    @Test fun defaultsMatchTheSpecStartingPoints() {
        assertEquals(2, TransferSettings.DEFAULT_STREAMS)
        assertEquals((4 * mib).toLong(), TransferSettings.DEFAULT_CHUNK_BYTES)
    }

    @Test fun allowedChunkSizesFitTheWireFormat() {
        assertTrue(TransferSettings.ALLOWED_CHUNK_BYTES.all { it <= MAX_CHUNK_BYTES })
    }
}
