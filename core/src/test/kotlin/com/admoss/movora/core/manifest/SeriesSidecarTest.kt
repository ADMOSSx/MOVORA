package com.admoss.movora.core.manifest

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class SeriesSidecarTest {
    @Test fun roundTripsSeriesAndFiles() {
        val m = ManifestFixtures.twoSeasons()
        val text = SeriesSidecar.encode(m.series.single(), m.files)
        assertEquals(m.series.single() to m.files, SeriesSidecar.decode(text))
    }

    @Test fun decodeOfGarbageThrowsFormatException() {
        assertFailsWith<ManifestFormatException> { SeriesSidecar.decode("nope") }
        assertFailsWith<ManifestFormatException> { SeriesSidecar.decode("{}") }
    }
}
