package com.admoss.movora.core.storage

import com.admoss.movora.core.transfer.FileJournal
import com.admoss.movora.core.transfer.FileState
import com.admoss.movora.core.transfer.JournalJson
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class JournalSlotsTest {
    private val h = "a".repeat(64)

    private fun journal(state: FileState, bitmap: Byte = 1) =
        FileJournal("file-1", 1000, h, 4L * 1024 * 1024, listOf(h), byteArrayOf(bitmap), state, "x.mkv", "key")

    private fun slotText(millis: Long, j: FileJournal) = JournalSlots.encode(millis, JournalJson.encode(j))

    @Test fun encodeThenDecodeRoundTrips() {
        val text = JournalSlots.encode(1234L, "{\"a\":1}")
        assertEquals(1234L to "{\"a\":1}", JournalSlots.decode(text))
    }

    @Test fun decodeOfGarbageIsNull() {
        assertNull(JournalSlots.decode(""))
        assertNull(JournalSlots.decode("no newline"))
        assertNull(JournalSlots.decode("notanumber\n{}"))
    }

    @Test fun writeSlotIsTheMissingOrOlderOne() {
        assertEquals(0, JournalSlots.slotToOverwrite(null, null))
        assertEquals(1, JournalSlots.slotToOverwrite(5L, null))
        assertEquals(0, JournalSlots.slotToOverwrite(null, 5L))
        assertEquals(0, JournalSlots.slotToOverwrite(5L, 9L))
        assertEquals(1, JournalSlots.slotToOverwrite(9L, 5L))
        assertEquals(0, JournalSlots.slotToOverwrite(7L, 7L))
    }

    @Test fun newestPicksTheLaterValidSlot() {
        val older = journal(FileState.RECEIVING)
        val newer = journal(FileState.VERIFYING)
        assertEquals(newer, JournalSlots.newest(slotText(10, older), slotText(20, newer)))
        assertEquals(newer, JournalSlots.newest(slotText(30, newer), slotText(20, older)))
    }

    @Test fun aTornWriteInTheNewestSlotFallsBackToTheOlderValidOne() {
        val good = journal(FileState.RECEIVING, 1)
        val torn = slotText(99, journal(FileState.VERIFYING)).let { it.substring(0, it.length / 2) }
        assertEquals(good, JournalSlots.newest(slotText(10, good), torn))
        assertEquals(good, JournalSlots.newest(torn, slotText(10, good)))
    }

    @Test fun aBitFlippedSlotIsRejectedByTheJournalChecksum() {
        val good = journal(FileState.RECEIVING, 1)
        val text = slotText(50, journal(FileState.COMMITTED, 1))
        val flipped = text.substring(0, text.length - 10) + (if (text[text.length - 10] == 'x') 'y' else 'x') + text.substring(text.length - 9)
        assertEquals(good, JournalSlots.newest(slotText(10, good), flipped))
    }

    @Test fun bothSlotsMissingOrCorruptGivesNull() {
        assertNull(JournalSlots.newest(null, null))
        assertNull(JournalSlots.newest("junk", "more junk"))
    }

    @Test fun slotFileNamesAreStableAndDistinct() {
        assertEquals("file-1.a.json", JournalSlots.slotName("file-1", 0))
        assertEquals("file-1.b.json", JournalSlots.slotName("file-1", 1))
    }
}
