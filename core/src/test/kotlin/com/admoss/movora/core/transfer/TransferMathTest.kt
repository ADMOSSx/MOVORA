package com.admoss.movora.core.transfer

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class TransferMathTest {
    @Test fun speedIsShownInMegabytesPerSecondWithOneDecimal() {
        assertEquals("28.4 MB/s", TransferMath.speedText(28_400_000.0))
        assertEquals("1.0 MB/s", TransferMath.speedText(1_000_000.0))
        assertEquals("0.1 MB/s", TransferMath.speedText(100_000.0))
    }

    @Test fun slowSpeedsAreShownInWholeKilobytesPerSecond() {
        assertEquals("99 KB/s", TransferMath.speedText(99_000.0))
        assertEquals("0 KB/s", TransferMath.speedText(0.0))
        assertEquals("0 KB/s", TransferMath.speedText(-5.0))
    }

    @Test fun sizesUseDecimalUnits() {
        assertEquals("0 B", TransferMath.bytesText(0))
        assertEquals("999 B", TransferMath.bytesText(999))
        assertEquals("1.0 KB", TransferMath.bytesText(1_000))
        assertEquals("18.2 GB", TransferMath.bytesText(18_200_000_000L))
        assertEquals("38.7 GB", TransferMath.bytesText(38_700_000_000L))
        assertEquals("4.3 GB", TransferMath.bytesText(4L * 1024 * 1024 * 1024 + 3))
    }

    @Test fun etaIsRemainingOverSpeedRoundedUp() {
        assertEquals(10L, TransferMath.etaSeconds(100_000_000, 10_000_000.0))
        assertEquals(11L, TransferMath.etaSeconds(100_000_001, 10_000_000.0))
    }

    @Test fun etaIsUnknownWhenTheSpeedIsTooLowAndZeroWhenNothingIsLeft() {
        assertNull(TransferMath.etaSeconds(100, 0.0))
        assertNull(TransferMath.etaSeconds(100, 500.0))
        assertEquals(0L, TransferMath.etaSeconds(0, 0.0))
        assertEquals(0L, TransferMath.etaSeconds(-5, 1_000_000.0))
    }

    @Test fun etaTextIsHumanReadable() {
        assertEquals("under a minute", TransferMath.etaText(30))
        assertEquals("5 min", TransferMath.etaText(5 * 60L))
        assertEquals("1 h 2 min", TransferMath.etaText(62 * 60L))
        assertEquals("2 h", TransferMath.etaText(2 * 3600L))
        assertEquals("calculating…", TransferMath.etaText(null))
    }

    @Test fun progressFractionIsClamped() {
        assertEquals(0f, TransferMath.fraction(0, 0))
        assertEquals(0.5f, TransferMath.fraction(50, 100))
        assertEquals(1f, TransferMath.fraction(150, 100))
        assertEquals(0f, TransferMath.fraction(-1, 100))
    }
}
