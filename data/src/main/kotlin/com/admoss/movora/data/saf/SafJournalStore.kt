package com.admoss.movora.data.saf

import android.os.ParcelFileDescriptor
import com.admoss.movora.core.storage.JournalSlots
import com.admoss.movora.core.storage.JournalStore
import com.admoss.movora.core.transfer.FileJournal
import com.admoss.movora.core.transfer.JournalJson
import java.io.IOException

/**
 * Journals stored as two alternating slot files per file id inside the chosen folder, so they survive reinstalling MOVORA
 * and a torn write never loses both copies (see core's JournalSlots). Blocking.
 */
class SafJournalStore(
    private val docs: SafDocs,
    private val dirDocId: String,
    private val clock: () -> Long = System::currentTimeMillis,
) : JournalStore {
    @Synchronized
    override fun save(j: FileJournal) {
        val a = readSlot(j.fileId, 0)
        val b = readSlot(j.fileId, 1)
        val slot = JournalSlots.slotToOverwrite(a?.let { JournalSlots.decode(it)?.first }, b?.let { JournalSlots.decode(it)?.first })
        // Never reuse a millisecond a surviving slot already has, so "newest" is unambiguous.
        val newestOther = listOfNotNull(a, b).mapNotNull { JournalSlots.decode(it)?.first }.maxOrNull() ?: 0L
        val stamp = maxOf(clock(), newestOther + 1)
        writeSlot(j.fileId, slot, JournalSlots.encode(stamp, JournalJson.encode(j)))
    }

    @Synchronized
    override fun load(fileId: String): FileJournal? = JournalSlots.newest(readSlot(fileId, 0), readSlot(fileId, 1))

    private fun readSlot(fileId: String, slot: Int): String? {
        val entry = docs.find(dirDocId, JournalSlots.slotName(fileId, slot)) ?: return null
        return try {
            ParcelFileDescriptor.AutoCloseInputStream(docs.openFd(entry.docId, "r")).use { String(it.readBytes(), Charsets.UTF_8) }
        } catch (e: IOException) {
            null
        }
    }

    private fun writeSlot(fileId: String, slot: Int, text: String) {
        val name = JournalSlots.slotName(fileId, slot)
        val docId = docs.find(dirDocId, name)?.docId ?: docs.createFile(dirDocId, name, "application/json") ?: throw IOException("could not create $name")
        ParcelFileDescriptor.AutoCloseOutputStream(docs.openFd(docId, "wt")).use {
            it.write(text.toByteArray(Charsets.UTF_8))
            it.flush()
            it.fd.sync()
        }
    }
}
