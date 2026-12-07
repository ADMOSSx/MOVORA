package com.admoss.movora.core.bench

import com.admoss.movora.core.storage.StorageMode
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class BenchmarkCsvTest {
    private val mib = 1024L * 1024
    private fun run(bytes: Long = 100_000_000, millis: Long = 4_000, band: String? = "5 GHz") = BenchRun(
        BenchConfig(BenchPhase.FULL_PIPELINE, 2, 4 * mib, "default", StorageMode.DIRECT), "SENDER", band, true, bytes, millis,
    )

    @Test fun headerThenOneRowPerRun() {
        val lines = BenchmarkCsv.encode("Pixel 9", "Android 16 (API 36)", listOf(run(), run(millis = 5_000))).trimEnd().lines()
        assertEquals(3, lines.size)
        assertEquals("device,android,role,phase,streams,chunk_mib,tls_suite,storage_mode,band,screen_on,bytes,millis,mb_per_s", lines[0])
    }

    @Test fun aRowCarriesTheMeasuredValues() {
        val row = BenchmarkCsv.encode("Pixel 9", "Android 16 (API 36)", listOf(run())).trimEnd().lines()[1]
        assertEquals("Pixel 9,Android 16 (API 36),SENDER,FULL_PIPELINE,2,4,default,DIRECT,5 GHz,true,100000000,4000,25.00", row)
    }

    @Test fun commasQuotesAndNewlinesInTheDeviceNameAreEscaped() {
        val text = BenchmarkCsv.encode("Acme, \"Fold\"\nX", "A", listOf(run()))
        assertTrue(text.contains("\"Acme, \"\"Fold\"\"\nX\""), text)
    }

    @Test fun speedIsDecimalMegabytesPerSecond() {
        assertEquals(25.0, BenchmarkCsv.mbPerSecond(100_000_000, 4_000)!!, 0.0001)
        assertEquals(0.5, BenchmarkCsv.mbPerSecond(1_000_000, 2_000)!!, 0.0001)
    }

    @Test fun zeroTimeLeavesTheSpeedCellEmptyInsteadOfDividingByZero() {
        assertNull(BenchmarkCsv.mbPerSecond(1_000, 0))
        assertTrue(BenchmarkCsv.encode("D", "A", listOf(run(millis = 0))).trimEnd().lines()[1].endsWith(",0,"))
    }

    @Test fun unknownBandIsAnEmptyCell() {
        val row = BenchmarkCsv.encode("D", "A", listOf(run(band = null))).trimEnd().lines()[1]
        assertTrue(row.contains("DIRECT,,true,"), row)
    }

    @Test fun noRunsStillGivesTheHeader() {
        assertEquals(1, BenchmarkCsv.encode("D", "A", emptyList()).trimEnd().lines().size)
    }

    @Test fun summaryAveragesOnlyRunsThatHaveATime() {
        val s = BenchmarkCsv.average(listOf(run(100_000_000, 4_000), run(100_000_000, 5_000), run(1, 0)))
        assertEquals(22.5, s!!, 0.0001)
        assertNull(BenchmarkCsv.average(emptyList()))
    }
}
