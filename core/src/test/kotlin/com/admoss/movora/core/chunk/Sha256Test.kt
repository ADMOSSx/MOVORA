package com.admoss.movora.core.chunk

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class Sha256Test {
    @Test fun hashOfAbcMatchesKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Sha256.hex("abc".toByteArray()))
    }

    @Test fun hashOfEmptyInputMatchesKnownVector() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", Sha256.hex(ByteArray(0)))
    }

    @Test fun hashOfSubRangeIgnoresSurroundingBytes() {
        val bytes = "xxabcyy".toByteArray()
        assertEquals(Sha256.hex("abc".toByteArray()), Sha256.hex(bytes, 2, 3))
    }

    @Test fun newDigestIsSha256() {
        assertEquals(32, Sha256.newDigest().digestLength)
        assertEquals("SHA-256", Sha256.newDigest().algorithm)
    }

    @Test fun toHexIsLowercaseAndZeroPadded() {
        assertEquals("000fff", Sha256.toHex(byteArrayOf(0x00, 0x0f, 0xff.toByte())))
    }
}
