package com.admoss.movora.core.manifest

import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class NameSanitizerTest {
    @Test fun replacesIllegalCharactersWithUnderscore() {
        assertEquals("A_B_C_.mkv", NameSanitizer.sanitize("A:B*C?.mkv"))
    }

    @Test fun replacesSeparatorsAndControlCharacters() {
        assertEquals("a_b_c", NameSanitizer.sanitize("a/b\\c"))
        assertEquals("a_b", NameSanitizer.sanitize("a\u0000b"))
    }

    @Test fun neverReturnsEmptyOrDotNames() {
        for (bad in listOf("", "   ", ".", "..", "...")) {
            val s = NameSanitizer.sanitize(bad)
            assertTrue(s.isNotEmpty() && s != "." && s != "..", "bad result '$s' for '$bad'")
        }
    }

    @Test fun keepsArabicAndNormalNamesUnchanged() {
        assertEquals("مسلسل.mkv", NameSanitizer.sanitize("مسلسل.mkv"))
        assertEquals("Better Call Saul S01E01.mkv", NameSanitizer.sanitize("Better Call Saul S01E01.mkv"))
    }

    @Test fun trimsSurroundingSpacesAndTrailingDots() {
        assertEquals("name.mkv", NameSanitizer.sanitize("  name.mkv  "))
        assertEquals("name", NameSanitizer.sanitize("name. ."))
    }

    @Test fun capsLengthAtTwoHundredKeepingExtension() {
        val s = NameSanitizer.sanitize("x".repeat(500) + ".mkv")
        assertTrue(s.length <= 200)
        assertTrue(s.endsWith(".mkv"))
        assertNotEquals("", s)
    }
}
