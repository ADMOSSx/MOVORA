package com.admoss.movora.core.wire

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class PairingTextTest {
    @Test fun groupsInFoursForReadingAloudOrTyping() {
        assertEquals("ABCD EFGH I", PairingText.group("ABCDEFGHI", 4))
        assertEquals("", PairingText.group("", 4))
    }

    @Test fun normaliseRemovesWhitespaceBreaksAndInvisibleCharacters() {
        assertEquals("MOVORA1:abcdef", PairingText.normalise("  MOVORA1:ab cd\nef\u00A0\u200B "))
    }

    @Test fun groupThenNormaliseRoundTrips() {
        val text = "MOVORA1:AbCdEf-_123"
        assertEquals(text, PairingText.normalise(PairingText.group(text, 4)))
    }
}
