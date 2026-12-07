package com.admoss.movora.core.bench

import com.admoss.movora.core.storage.StorageMode
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class BenchRunJsonTest {
    private val run = BenchRun(
        BenchConfig(BenchPhase.FULL_PIPELINE, 2, 4L * 1024 * 1024, "TLS_AES_128_GCM_SHA256", StorageMode.STAGED), "RECEIVER", "5 GHz", false, 5_368_709_120L, 183_000,
    )

    @Test fun aRunRoundTripsIncludingAFiveGiBByteCount() {
        assertEquals(run, BenchRunJson.decode(BenchRunJson.encode(run)))
    }

    @Test fun anUnknownBandRoundTripsAsNull() {
        val r = run.copy(band = null)
        assertEquals(null, BenchRunJson.decode(BenchRunJson.encode(r))!!.band)
    }

    @Test fun encodedRunsAreSingleLines() {
        assertEquals(1, BenchRunJson.encode(run).lines().size)
    }

    @Test fun garbageAndUnknownEnumsDecodeToNullInsteadOfThrowing() {
        assertNull(BenchRunJson.decode("not json"))
        assertNull(BenchRunJson.decode("{}"))
        assertNull(BenchRunJson.decode(BenchRunJson.encode(run).replace("FULL_PIPELINE", "WARP_SPEED")))
        assertNull(BenchRunJson.decode(BenchRunJson.encode(run).replace("STAGED", "TELEPORT")))
    }

    @Test fun manyLinesDecodeSkippingTheBrokenOnes() {
        val text = listOf(BenchRunJson.encode(run), "garbage", BenchRunJson.encode(run.copy(config = run.config.copy(streams = 4)))).joinToString("\n")
        assertEquals(listOf(2, 4), BenchRunJson.decodeAll(text).map { it.config.streams })
    }
}
