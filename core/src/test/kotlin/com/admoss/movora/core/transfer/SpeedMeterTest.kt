package com.admoss.movora.core.transfer

import kotlin.concurrent.thread
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class SpeedMeterTest {
    private val mb = 1_000_000L

    @Test fun tenMegabytesPerSecondOverTheTwoSecondWindow() {
        val m = SpeedMeter()
        m.record(10 * mb, 0); m.record(10 * mb, 1000)
        assertEquals(10.0 * mb, m.bytesPerSecond(1500), 1.0)
    }

    @Test fun returnsZeroAfterFiveSecondsOfSilence() {
        val m = SpeedMeter()
        m.record(10 * mb, 0); m.record(10 * mb, 1000)
        assertEquals(0.0, m.bytesPerSecond(6000))
    }

    @Test fun sampleExactlyAtTheWindowEdgeIsExcluded() {
        val m = SpeedMeter()
        m.record(10 * mb, 0)
        assertEquals(0.0, m.bytesPerSecond(2000))
        assertEquals(5.0 * mb, m.bytesPerSecond(1999), 1.0)
    }

    @Test fun noSamplesMeansZero() {
        assertEquals(0.0, SpeedMeter().bytesPerSecond(123))
    }

    @Test fun customWindowIsHonoured() {
        val m = SpeedMeter(windowMs = 1000)
        m.record(4 * mb, 0)
        assertEquals(4.0 * mb, m.bytesPerSecond(500), 1.0)
        assertEquals(0.0, m.bytesPerSecond(1000))
    }

    @Test fun resetForgetsEverything() {
        val m = SpeedMeter()
        m.record(mb, 0); m.reset()
        assertEquals(0.0, m.bytesPerSecond(10))
    }

    @Test fun concurrentRecordingFromTwoStreamsLosesNothing() {
        val m = SpeedMeter(windowMs = 10_000)
        val ts = List(2) { thread { repeat(5000) { m.record(1000, 100) } } }
        ts.forEach { it.join() }
        assertEquals(10_000_000.0 / 10.0, m.bytesPerSecond(200), 1.0)
    }
}
