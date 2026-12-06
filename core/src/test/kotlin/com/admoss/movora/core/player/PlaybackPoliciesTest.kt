package com.admoss.movora.core.player

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class PlaybackPoliciesTest {
    private val minute = 60_000L
    private val hour = 60 * minute

    @Test fun resumeStartsFromTheBeginningWhenLessThanTenSecondsIn() {
        assertEquals(0, PlaybackPolicies.resumePositionMs(9_999, hour))
        assertEquals(10_000, PlaybackPolicies.resumePositionMs(10_000, hour))
    }

    @Test fun resumeStartsFromTheBeginningWhenWithinTheLastNinetySeconds() {
        assertEquals(0, PlaybackPolicies.resumePositionMs(hour - 90_000, hour))
        assertEquals(hour - 90_001, PlaybackPolicies.resumePositionMs(hour - 90_001, hour))
    }

    @Test fun resumeKeepsAMidFilePosition() {
        assertEquals(25 * minute, PlaybackPolicies.resumePositionMs(25 * minute, hour))
    }

    @Test fun resumeWithUnknownDurationKeepsThePositionOnceTenSecondsIn() {
        assertEquals(0, PlaybackPolicies.resumePositionMs(5_000, 0))
        assertEquals(30_000, PlaybackPolicies.resumePositionMs(30_000, 0))
        assertEquals(30_000, PlaybackPolicies.resumePositionMs(30_000, -1))
    }

    @Test fun resumeNeverReturnsANegativeOrPastEndPosition() {
        assertEquals(0, PlaybackPolicies.resumePositionMs(-5, hour))
        assertEquals(0, PlaybackPolicies.resumePositionMs(2 * hour, hour))
    }

    @Test fun isFinishedWhenWithinTheLastNinetySecondsOfAKnownDuration() {
        assertTrue(PlaybackPolicies.isFinished(hour - 90_000, hour))
        assertTrue(PlaybackPolicies.isFinished(hour, hour))
        assertFalse(PlaybackPolicies.isFinished(hour - 90_001, hour))
        assertFalse(PlaybackPolicies.isFinished(hour, 0), "unknown duration is never finished")
    }

    @Test fun nextEpisodeSkipsGapsInTheSeason() {
        val all = listOf(1 to 1, 1 to 2, 1 to 3, 1 to 5, 2 to 1)
        assertEquals(1 to 5, PlaybackPolicies.nextEpisode(1 to 3, all))
    }

    @Test fun nextEpisodeCrossesIntoTheNextSeason() {
        assertEquals(2 to 1, PlaybackPolicies.nextEpisode(1 to 5, listOf(1 to 1, 1 to 5, 2 to 1)))
    }

    @Test fun nextEpisodeAfterTheLastOneIsNull() {
        assertNull(PlaybackPolicies.nextEpisode(2 to 1, listOf(1 to 1, 2 to 1)))
    }

    @Test fun nextEpisodeWorksOnUnsortedInputWithDuplicates() {
        val all = listOf(2 to 1, 1 to 2, 1 to 1, 1 to 2, 1 to 3)
        assertEquals(1 to 3, PlaybackPolicies.nextEpisode(1 to 2, all))
    }

    @Test fun nextEpisodeWhenTheCurrentOneIsNotInTheListTakesTheNextLarger() {
        assertEquals(1 to 4, PlaybackPolicies.nextEpisode(1 to 3, listOf(1 to 1, 1 to 4)))
    }

    @Test fun specialsNeverAutoPlayAfterARegularEpisodeButCanPlayInOrderAmongThemselves() {
        assertNull(PlaybackPolicies.nextEpisode(1 to 8, listOf(0 to 1, 0 to 2, 1 to 8)))
        assertEquals(0 to 2, PlaybackPolicies.nextEpisode(0 to 1, listOf(0 to 1, 0 to 2, 1 to 1)))
    }

    @Test fun theLastSpecialDoesNotAutoPlayIntoSeasonOne() {
        assertNull(PlaybackPolicies.nextEpisode(0 to 2, listOf(0 to 1, 0 to 2, 1 to 1)))
    }

    @Test fun timingConstantsMatchTheSpec() {
        assertEquals(5_000L, PlaybackPolicies.AUTO_NEXT_COUNTDOWN_MS)
        assertEquals(5_000L, PlaybackPolicies.SAVE_INTERVAL_MS)
        assertEquals(0.5f, PlaybackPolicies.MIN_SPEED)
        assertEquals(2.0f, PlaybackPolicies.MAX_SPEED)
    }

    @Test fun clockFormatsMinutesAndHours() {
        assertEquals("0:00", PlaybackPolicies.clock(0))
        assertEquals("0:09", PlaybackPolicies.clock(9_999))
        assertEquals("1:05", PlaybackPolicies.clock(65_000))
        assertEquals("59:59", PlaybackPolicies.clock(3_599_000))
        assertEquals("1:01:01", PlaybackPolicies.clock(3_661_000))
        assertEquals("0:00", PlaybackPolicies.clock(-5))
    }

    @Test fun speedStepsAreTheOnesTheSpecOffers() {
        assertEquals(listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f), PlaybackPolicies.SPEED_STEPS)
    }

    @Test fun clampSpeedKeepsTheSpecRange() {
        assertEquals(0.5f, PlaybackPolicies.clampSpeed(0.1f))
        assertEquals(2.0f, PlaybackPolicies.clampSpeed(5f))
        assertEquals(1.25f, PlaybackPolicies.clampSpeed(1.25f))
    }
}
