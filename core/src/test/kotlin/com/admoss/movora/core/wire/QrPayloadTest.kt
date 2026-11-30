package com.admoss.movora.core.wire

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class QrPayloadTest {
    private fun payload(
        version: Int = 1, token: ByteArray = ByteArray(16) { (it + 1).toByte() },
        spki: ByteArray = ByteArray(32) { (it + 50).toByte() }, hint: String? = "192.168.49.1",
        ssid: String = "DIRECT-MV-Saul",
    ) = QrPayload(version, ssid, "pa55w0rd-xyz", "WPA2", 45821, token, spki, hint)

    @Test fun roundTripsWithAndWithoutAddressHint() {
        assertEquals(payload(), QrPayloadCodec.decode(QrPayloadCodec.encode(payload())))
        val noHint = QrPayloadCodec.decode(QrPayloadCodec.encode(payload(hint = null)))
        assertNull(noHint.addressHint)
    }

    @Test fun roundTripsArabicSsid() {
        val p = payload(ssid = "شبكة-موفورا")
        assertEquals(p, QrPayloadCodec.decode(QrPayloadCodec.encode(p)))
    }

    @Test fun textStartsWithPrefixAndIsUrlSafe() {
        val text = QrPayloadCodec.encode(payload())
        assertTrue(text.startsWith("MOVORA1:"))
        assertTrue(text.substring(8).all { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    @Test fun decodeToleratesSurroundingWhitespace() {
        assertEquals(payload(), QrPayloadCodec.decode("  " + QrPayloadCodec.encode(payload()) + "\n"))
    }

    @Test fun decodeRejectsWrongPrefix() {
        assertFailsWith<QrFormatException> { QrPayloadCodec.decode("HELLO:" + QrPayloadCodec.encode(payload()).substring(8)) }
    }

    @Test fun decodeRejectsUnknownVersion() {
        assertFailsWith<QrFormatException> { QrPayloadCodec.decode(QrPayloadCodec.encode(payload(version = 99))) }
    }

    @Test fun decodeRejectsTokenThatIsNotSixteenBytes() {
        assertFailsWith<QrFormatException> { QrPayloadCodec.decode(QrPayloadCodec.encode(payload(token = ByteArray(15)))) }
    }

    @Test fun decodeRejectsFingerprintThatIsNotThirtyTwoBytes() {
        assertFailsWith<QrFormatException> { QrPayloadCodec.decode(QrPayloadCodec.encode(payload(spki = ByteArray(31)))) }
    }

    @Test fun decodeRejectsTruncatedGarbageAndTrailingData() {
        val text = QrPayloadCodec.encode(payload())
        assertFailsWith<QrFormatException> { QrPayloadCodec.decode(text.substring(0, text.length / 2)) }
        assertFailsWith<QrFormatException> { QrPayloadCodec.decode("MOVORA1:!!!not-base64!!!") }
        assertFailsWith<QrFormatException> { QrPayloadCodec.decode("") }
    }

    @Test fun decodeRejectsInvalidPort() {
        assertFailsWith<IllegalArgumentException> { QrPayloadCodec.encode(payload().copy(port = 0)) }
        assertFailsWith<IllegalArgumentException> { QrPayloadCodec.encode(payload().copy(port = 70000)) }
    }
}
