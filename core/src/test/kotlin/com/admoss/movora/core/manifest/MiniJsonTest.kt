package com.admoss.movora.core.manifest

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class MiniJsonTest {
    @Test fun parsesNestedStructuresAndNumberTypes() {
        val v = MiniJson.parse("""{"a":[1,2,{"b":null}],"big":5368709120,"f":1.5,"t":true,"s":"x"}""") as Map<*, *>
        assertEquals(listOf(1L, 2L, mapOf("b" to null)), v["a"])
        assertEquals(5368709120L, v["big"])
        assertEquals(1.5, v["f"])
        assertEquals(true, v["t"])
        assertEquals("x", v["s"])
    }

    @Test fun writeThenParseRoundTripsEscapesAndUnicode() {
        val original = mapOf("k" to "quote\" back\\ nl\n tab\t ctrl\u0001 arabic مسلسل emoji \uD83C\uDFAC")
        assertEquals(original, MiniJson.parse(MiniJson.write(original)))
    }

    @Test fun rejectsTrailingGarbage() {
        assertFailsWith<IllegalArgumentException> { MiniJson.parse("{} x") }
    }

    @Test fun rejectsEmptyAndTruncatedInput() {
        assertFailsWith<IllegalArgumentException> { MiniJson.parse("") }
        assertFailsWith<IllegalArgumentException> { MiniJson.parse("""{"a":""") }
    }

    @Test fun deepNestingIsRejectedNotAStackOverflow() {
        assertFailsWith<IllegalArgumentException> { MiniJson.parse("[".repeat(10_000)) }
    }

    @Test fun integerTooLargeForLongIsRejected() {
        assertFailsWith<IllegalArgumentException> { MiniJson.parse("99999999999999999999999") }
    }

    @Test fun writeRejectsNaN() {
        assertFailsWith<IllegalArgumentException> { MiniJson.write(Double.NaN) }
    }
}
