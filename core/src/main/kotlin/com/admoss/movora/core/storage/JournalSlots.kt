package com.admoss.movora.core.storage

import com.admoss.movora.core.transfer.CorruptJournalException
import com.admoss.movora.core.transfer.FileJournal
import com.admoss.movora.core.transfer.JournalJson

/**
 * Crash-safe journal storage without relying on rename: each journal has two slot files (a and b). A save overwrites the
 * older slot, so the newer one survives a torn write, and a load picks the newest slot that passes the journal checksum.
 * A slot file is "<millis>\n<journal text>".
 */
object JournalSlots {
    fun slotName(fileId: String, slot: Int): String = "$fileId.${if (slot == 0) "a" else "b"}.json"

    fun encode(millis: Long, journalText: String): String = "$millis\n$journalText"

    fun decode(text: String): Pair<Long, String>? {
        val newline = text.indexOf('\n')
        if (newline <= 0) return null
        val millis = text.substring(0, newline).toLongOrNull() ?: return null
        return millis to text.substring(newline + 1)
    }

    /** Which slot to write next (0 = a, 1 = b): a missing slot first, otherwise the older one. */
    fun slotToOverwrite(aMillis: Long?, bMillis: Long?): Int = when {
        aMillis == null -> 0
        bMillis == null -> 1
        aMillis <= bMillis -> 0
        else -> 1
    }

    /** The newest slot whose text decodes and passes the journal checksum, or null when neither does. */
    fun newest(aText: String?, bText: String?): FileJournal? {
        val a = parse(aText)
        val b = parse(bText)
        return when {
            a == null -> b?.second
            b == null -> a.second
            b.first > a.first -> b.second
            else -> a.second
        }
    }

    private fun parse(text: String?): Pair<Long, FileJournal>? {
        val (millis, body) = decode(text ?: return null) ?: return null
        return try {
            millis to JournalJson.decode(body)
        } catch (e: CorruptJournalException) {
            null
        }
    }
}
