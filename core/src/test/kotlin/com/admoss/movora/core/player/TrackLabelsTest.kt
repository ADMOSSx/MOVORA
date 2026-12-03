package com.admoss.movora.core.player

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class TrackLabelsTest {
    @Test fun audioLabelUsesTheLanguageNameAndChannelLayout() {
        assertEquals("English (Stereo)", TrackLabels.label("en", null, 2, 1))
        assertEquals("Arabic (5.1)", TrackLabels.label("ar", null, 6, 2))
        assertEquals("French (Mono)", TrackLabels.label("fr", null, 1, 1))
        assertEquals("Spanish (7.1)", TrackLabels.label("es", null, 8, 1))
    }

    @Test fun anExplicitLabelWinsOverTheLanguage() {
        assertEquals("Director's commentary (Stereo)", TrackLabels.label("en", "Director's commentary", 2, 1))
    }

    @Test fun blankLabelIsTreatedAsMissing() {
        assertEquals("English", TrackLabels.label("en", "  ", 0, 1))
    }

    @Test fun unknownLanguageFallsBackToTheTrackNumber() {
        assertEquals("Track 3", TrackLabels.label(null, null, 0, 3))
        assertEquals("Track 3", TrackLabels.label("und", null, 0, 3))
        assertEquals("Track 3", TrackLabels.label("", null, 0, 3))
    }

    @Test fun anUnrecognisedLanguageCodeIsShownUppercase() {
        assertEquals("XX", TrackLabels.label("xx", null, 0, 1))
    }

    @Test fun threeLetterAndRegionLanguageCodesAreUnderstood() {
        assertEquals("English", TrackLabels.label("eng", null, 0, 1))
        assertEquals("English", TrackLabels.label("en-US", null, 0, 1))
    }

    @Test fun otherChannelCountsAreShownAsNumbers() {
        assertEquals("English (3 ch)", TrackLabels.label("en", null, 3, 1))
    }

    @Test fun subtitleMimeTypesFollowTheFileExtension() {
        assertEquals("application/x-subrip", TrackLabels.subtitleMime("srt"))
        assertEquals("text/vtt", TrackLabels.subtitleMime("VTT"))
        assertEquals("text/x-ssa", TrackLabels.subtitleMime("ass"))
        assertEquals("text/x-ssa", TrackLabels.subtitleMime("ssa"))
        assertNull(TrackLabels.subtitleMime("txt"))
    }

    @Test fun preferredLanguageMatchesByPrimaryLanguage() {
        assertEquals(1, TrackLabels.indexOfPreferred(listOf("fr", "en-US", "ar"), "en"))
        assertEquals(1, TrackLabels.indexOfPreferred(listOf("fr", "eng", "ar"), "en"))
        assertEquals(2, TrackLabels.indexOfPreferred(listOf("fr", "en", "ar"), "ara"))
    }

    @Test fun noPreferenceOrNoMatchGivesNull() {
        assertNull(TrackLabels.indexOfPreferred(listOf("fr", "en"), null))
        assertNull(TrackLabels.indexOfPreferred(listOf("fr", "en"), ""))
        assertNull(TrackLabels.indexOfPreferred(listOf("fr", "en"), "de"))
        assertNull(TrackLabels.indexOfPreferred(listOf(null, "und"), "en"))
        assertNull(TrackLabels.indexOfPreferred(emptyList(), "en"))
    }

    @Test fun theFirstMatchWins() {
        assertEquals(0, TrackLabels.indexOfPreferred(listOf("en", "en-GB"), "en"))
    }
}
