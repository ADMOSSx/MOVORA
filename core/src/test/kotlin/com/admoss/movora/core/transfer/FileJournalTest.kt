package com.admoss.movora.core.transfer

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class FileJournalTest {
    private val h = "a".repeat(64)
    private val mib = 1024L * 1024

    private fun journal(
        size: Long = 9 * mib, table: List<String> = List(3) { h }, bitmap: ByteArray = byteArrayOf(0b101),
        state: FileState = FileState.RECEIVING, finalName: String? = null,
    ) = FileJournal("file-1", size, h, 4 * mib, table, bitmap, state, finalName, "content://tree/doc|123|9437184")

    @Test fun roundTripsIncludingFinalNameAndArabicKey() {
        val j = journal(state = FileState.FINALIZING, finalName = "الحلقة 1.mkv")
        assertEquals(j, JournalJson.decode(JournalJson.encode(j)))
    }

    @Test fun everySingleCharacterCorruptionIsDetected() {
        val text = JournalJson.encode(journal(finalName = "S01E01.mkv"))
        for (i in text.indices) {
            val flipped = text.substring(0, i) + (if (text[i] == 'x') 'y' else 'x') + text.substring(i + 1)
            assertFailsWith<CorruptJournalException>("corruption at index $i should be detected") { JournalJson.decode(flipped) }
        }
    }

    @Test fun truncatedAndGarbageTextIsCorrupt() {
        val text = JournalJson.encode(journal())
        assertFailsWith<CorruptJournalException> { JournalJson.decode(text.substring(0, text.length / 2)) }
        assertFailsWith<CorruptJournalException> { JournalJson.decode("not a journal") }
        assertFailsWith<CorruptJournalException> { JournalJson.decode("") }
    }

    @Test fun inconsistentChunkTableOrBitmapIsCorrupt() {
        assertFailsWith<CorruptJournalException> { JournalJson.decode(JournalJson.encode(journal(table = List(2) { h }))) }
        assertFailsWith<CorruptJournalException> { JournalJson.decode(JournalJson.encode(journal(bitmap = ByteArray(2)))) }
    }

    @Test fun equalityComparesBitmapByContent() {
        assertEquals(journal(), journal())
        assertEquals(journal().hashCode(), journal().hashCode())
    }

    @Test fun allFileStatesRoundTrip() {
        for (s in FileState.values()) assertEquals(s, JournalJson.decode(JournalJson.encode(journal(state = s))).state)
    }
}
