package com.admoss.movora.core.transfer

import com.admoss.movora.core.storage.JournalStore
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class ReceiverHookTest {
    @Test fun theManifestHookRunsBeforeAnyJournalIsRead() {
        val rig = Rig(1024, "a.mkv" to bytes(1, 3000))
        val events = CopyOnWriteArrayList<String>()
        val journals = object : JournalStore {
            override fun save(j: FileJournal) { events += "save"; rig.journals.save(j) }
            override fun load(fileId: String): FileJournal? { events += "load"; return rig.journals.load(fileId) }
        }
        val receiver = TransferReceiver(
            { rig.sinks.getValue(it.fileId) }, journals, { Long.MAX_VALUE / 4 }, RecordingListener(), 1,
            heartbeatMs = 200, watchdogMs = 10_000, onManifestDecoded = { m -> events += "hook:${m.sessionId}" },
        )
        rig.transfer(rig.sender(RecordingListener(), streams = 1), receiver)
        assertEquals("hook:sess-1", events.first())
        assertTrue("load" in events && "save" in events)
    }

    @Test fun theReceiverReportsTheChunkSizeTheSenderChose() {
        val rig = Rig(2048, "a.mkv" to bytes(2, 5000))
        val receiver = rig.receiver(RecordingListener(), streams = 1)
        assertEquals(0, receiver.chunkSizeBytes, "unknown before connecting")
        rig.transfer(rig.sender(RecordingListener(), streams = 1), receiver)
        assertEquals(2048, receiver.chunkSizeBytes)
    }
}
