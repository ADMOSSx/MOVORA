package com.admoss.movora.core.manifest

import com.admoss.movora.core.manifest.ManifestFixtures.file
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class ManifestJsonTest {
    @Test fun roundTripsArabicTitleAndFiveGiBFile() {
        val big = file("v9", "مسلسل/الموسم 1/الحلقة 1.mkv", 5L * 1024 * 1024 * 1024)
        val m = TransferManifest(
            "s1", MANIFEST_VERSION, listOf(big),
            listOf(ManifestSeries("مسلسل", null, null, listOf(ManifestEpisode(1, 1, "الحلقة", "v9", emptyList())))),
            listOf(ManifestMovie("فيلم", "v9", null, emptyList())),
        )
        assertEquals(m, ManifestJson.decode(ManifestJson.encode(m)))
    }

    @Test fun roundTripsFullFixture() {
        val m = ManifestFixtures.twoSeasons()
        assertEquals(m, ManifestJson.decode(ManifestJson.encode(m)))
    }

    @Test fun decodeOfNonJsonThrowsFormatException() {
        assertFailsWith<ManifestFormatException> { ManifestJson.decode("not json") }
    }

    @Test fun decodeWithMissingFieldThrowsFormatException() {
        assertFailsWith<ManifestFormatException> { ManifestJson.decode("{}") }
    }

    @Test fun decodeWithWrongTypeThrowsFormatException() {
        val bad = ManifestJson.encode(ManifestFixtures.twoSeasons()).replace("\"sizeBytes\":1000", "\"sizeBytes\":\"1000\"")
        assertFailsWith<ManifestFormatException> { ManifestJson.decode(bad) }
    }

    @Test fun decodeWithUnknownRoleThrowsFormatException() {
        val bad = ManifestJson.encode(ManifestFixtures.twoSeasons()).replace("\"POSTER\"", "\"BOGUS\"")
        assertFailsWith<ManifestFormatException> { ManifestJson.decode(bad) }
    }
}
