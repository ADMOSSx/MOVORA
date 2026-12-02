package com.admoss.movora.core.transfer

import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.ManifestMovie
import com.admoss.movora.core.manifest.FileRole
import com.admoss.movora.core.manifest.MANIFEST_VERSION
import com.admoss.movora.core.manifest.TransferManifest
import com.admoss.movora.core.security.TlsContexts
import com.admoss.movora.core.transfer.SessionState.*
import com.admoss.movora.core.wire.Frame
import java.net.InetAddress
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class TransferEngineTest {
    private val mib = 1024 * 1024

    private fun assertSame(expected: ByteArray, actual: ByteArray, what: String) = assertContentEquals(expected, actual, what)

    private fun List<SessionState>.containsInOrder(vararg wanted: SessionState): Boolean {
        var i = 0
        for (s in this) if (i < wanted.size && s == wanted[i]) i++
        return i == wanted.size
    }

    // (a) byte-identical delivery of degenerate and normal files over real TLS 1.3 sockets
    @Test fun zeroByteOneByteAndMultiChunkFilesArriveIdenticalAndVerified() {
        val rig = Rig(4 * mib, "zero.mkv" to ByteArray(0), "one.mkv" to bytes(1, 1), "big.mkv" to bytes(2, 9 * mib + 3))
        val sl = RecordingListener(); val rl = RecordingListener()
        val sender = rig.sender(sl)
        rig.transfer(sender, rig.receiver(rl))
        rig.assertAllFilesIdentical(::assertSame)
        assertEquals(rig.ids.toSet(), rl.verified.toSet())
        assertTrue(rl.errors.isEmpty(), "receiver errors: ${rl.errors}")
        assertEquals(COMPLETE, rl.finalState)
        assertEquals(COMPLETE, sl.finalState)
        assertTrue(rl.states.containsInOrder(CONNECTED, TRANSFERRING, VERIFYING, COMPLETE), "states ${rl.states}")
        assertEquals(4L, sender.chunksSent.get()) // 1 + 3 chunks; the zero-byte file sends none
        assertEquals(rig.files.sumOf { it.sizeBytes }, rl.lastTotal)
        assertEquals(rl.lastTotal, rl.lastDone)
        rig.files.forEach { assertEquals(Sha256.hex(rig.sinks.getValue(it.fileId).data), it.sha256) }
    }

    @Test fun smallChunkSizesWithManyChunksAndOneStream() {
        val rig = Rig(1024, "a.mkv" to bytes(3, 50_000), "b.mkv" to bytes(4, 2_048))
        val rl = RecordingListener()
        rig.transfer(rig.sender(RecordingListener(), streams = 1), rig.receiver(rl, streams = 1))
        rig.assertAllFilesIdentical(::assertSame)
        assertEquals(COMPLETE, rl.finalState)
    }

    // (b) token handling
    @Test fun twoWrongTokensThenTheCorrectOneStillTransfers() {
        val rig = Rig(1024, "a.mkv" to bytes(5, 5_000))
        val server = rig.server()
        val sender = rig.sender(RecordingListener())
        val t = thread(isDaemon = true) { sender.serve(server, com.admoss.movora.core.security.TokenGate(rig.token)) }
        repeat(2) {
            val bad = RecordingListener()
            rig.receiver(bad).run("127.0.0.1", server.localPort, rig.clientCtx, ByteArray(16) { 99 })
            assertTrue(bad.errors.isNotEmpty(), "wrong token must be reported")
            assertEquals(FAILED, bad.finalState)
            assertEquals(0, rig.sinks.getValue("f0").writes.get())
        }
        val good = RecordingListener()
        rig.receiver(good).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        t.join(15_000); server.close()
        assertEquals(COMPLETE, good.finalState)
        rig.assertAllFilesIdentical(::assertSame)
    }

    @Test fun threeWrongTokensLockTheSenderAndLaterAttemptsAreRefused() {
        val rig = Rig(1024, "a.mkv" to bytes(5, 5_000))
        val server = rig.server()
        val sl = RecordingListener()
        val sender = rig.sender(sl)
        val t = thread(isDaemon = true) { sender.serve(server, com.admoss.movora.core.security.TokenGate(rig.token)) }
        repeat(3) { rig.receiver(RecordingListener()).run("127.0.0.1", server.localPort, rig.clientCtx, ByteArray(16) { 99 }) }
        t.join(15_000)
        assertFalse(t.isAlive, "sender must stop serving after lockout")
        assertTrue(sl.errors.any { "lock" in it.lowercase() || "wrong" in it.lowercase() }, "sender errors ${sl.errors}")
        val late = RecordingListener()
        rig.receiver(late).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        assertTrue(late.errors.isNotEmpty())
        assertEquals(0, rig.sinks.getValue("f0").writes.get())
        server.close()
    }

    // (c) TLS 1.2 is refused, and the sender keeps serving
    @Test fun aTls12OnlyClientCannotConnectAndTheSenderKeepsServing() {
        val rig = Rig(1024, "a.mkv" to bytes(6, 3_000))
        val server = rig.server()
        val sender = rig.sender(RecordingListener())
        val t = thread(isDaemon = true) { sender.serve(server, com.admoss.movora.core.security.TokenGate(rig.token)) }
        val old = rig.clientCtx.socketFactory.createSocket(InetAddress.getLoopbackAddress(), server.localPort) as SSLSocket
        old.soTimeout = 10_000
        old.enabledProtocols = arrayOf("TLSv1.2")
        assertFailsWith<SSLException> { old.startHandshake() }
        old.close()
        val rl = RecordingListener()
        rig.receiver(rl).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        t.join(15_000); server.close()
        assertEquals(COMPLETE, rl.finalState)
    }

    // (d) interrupted transfer resumes and only the missing chunks are sent again
    @Test fun resumeAfterADroppedConnectionSendsOnlyTheMissingChunks() {
        val rig = Rig(1024, "a.mkv" to bytes(7, 13 * 1024 + 5))
        val sink = rig.sinks.getValue("f0")
        val first = RecordingListener()
        val receiver1 = rig.receiver(first)
        sink.onWrite = { n -> if (n == 4) receiver1.abort() } // the 4th write is in flight, so the first 3 are recorded
        val sender1 = rig.sender(RecordingListener())
        rig.transfer(sender1, receiver1)
        sink.onWrite = null
        assertTrue(first.states.contains(INTERRUPTED), "first run states ${first.states}")
        val journal = rig.journals.load("f0")!!
        val doneBefore = ChunkTracker.fromBitmap(journal.completedBitmap, journal.chunkSha256.size).completedCount
        assertTrue(doneBefore >= 3 && doneBefore < 14, "completed before resume: $doneBefore")

        val second = RecordingListener()
        val sender2 = rig.sender(RecordingListener())
        rig.transfer(sender2, rig.receiver(second))
        assertEquals((14 - doneBefore).toLong(), sender2.chunksSent.get(), "chunks resent")
        assertEquals(COMPLETE, second.finalState)
        rig.assertAllFilesIdentical(::assertSame)
    }

    @Test fun aSessionWhoseManifestIdentityChangedDiscardsTheOldPartialData() {
        val rig = Rig(1024, "a.mkv" to bytes(8, 6 * 1024))
        val stale = FileJournal("f0", 6L * 1024, "b".repeat(64), 1024, List(6) { "c".repeat(64) }, byteArrayOf(0b111111), FileState.RECEIVING, "a.mkv", "old")
        rig.journals.save(stale)
        val sender = rig.sender(RecordingListener())
        rig.transfer(sender, rig.receiver(RecordingListener()))
        assertEquals(6L, sender.chunksSent.get(), "all chunks must be resent when the file identity differs")
        rig.assertAllFilesIdentical(::assertSame)
    }

    // (e) a chunk corrupted in transit is re-requested once
    @Test fun aCorruptedChunkIsRequestedAgainAndTheFileEndsCorrect() {
        val rig = Rig(1024, "a.mkv" to bytes(9, 5 * 1024))
        val sender = rig.sender(RecordingListener())
        var corrupted = false
        sender.corruptChunkForTesting = { _, index, data -> if (index == 1 && !corrupted) { corrupted = true; data[0] = (data[0] + 1).toByte() } }
        val rl = RecordingListener()
        rig.transfer(sender, rig.receiver(rl))
        assertTrue(corrupted)
        assertEquals(6L, sender.chunksSent.get(), "5 chunks plus one resend")
        assertTrue(rl.errors.isEmpty(), "errors ${rl.errors}")
        rig.assertAllFilesIdentical(::assertSame)
    }

    // (f) hostile or sloppy sender behaviour
    @Test fun duplicateAndOutOfOrderChunksNeverCorruptTheOutput() {
        val rig = Rig(1024, "a.mkv" to bytes(10, 7 * 1024 + 9))
        val server = rig.server()
        val peer = rig.fakeSender(server) { c ->
            rig.fakeHandshake(c); rig.fakeManifest(c); rig.fakeReadHaves(c); rig.fakeSendTables(c)
            rig.chunkFrames(0).reversed().forEach { c.send(it); c.send(it) } // reversed and every chunk twice
            c.send(Frame.FileDone("f0", rig.files[0].sha256))
            runCatching { while (true) c.read() }
        }
        val rl = RecordingListener()
        rig.receiver(rl, streams = 1).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        server.close(); peer.join(5_000)
        assertEquals(COMPLETE, rl.finalState, "errors ${rl.errors}")
        assertEquals(rig.totalChunks, rig.sinks.getValue("f0").writes.get(), "each chunk written exactly once")
        rig.assertAllFilesIdentical(::assertSame)
    }

    @Test fun aChunkForAnUnknownFileFailsTheTransferWithoutThrowing() {
        val rig = Rig(1024, "a.mkv" to bytes(11, 3 * 1024))
        val server = rig.server()
        val peer = rig.fakeSender(server) { c ->
            rig.fakeHandshake(c); rig.fakeManifest(c); rig.fakeReadHaves(c); rig.fakeSendTables(c)
            c.send(Frame.Chunk("nope", 0, ByteArray(10)))
            runCatching { while (true) c.read() }
        }
        val rl = RecordingListener()
        rig.receiver(rl, streams = 1).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        server.close(); peer.join(5_000)
        assertEquals(FAILED, rl.finalState)
        assertTrue(rl.errors.isNotEmpty())
    }

    @Test fun aChunkIndexBeyondTheFileFailsTheTransfer() {
        val rig = Rig(1024, "a.mkv" to bytes(12, 3 * 1024))
        val server = rig.server()
        val peer = rig.fakeSender(server) { c ->
            rig.fakeHandshake(c); rig.fakeManifest(c); rig.fakeReadHaves(c); rig.fakeSendTables(c)
            c.send(Frame.Chunk("f0", 999, ByteArray(1024)))
            runCatching { while (true) c.read() }
        }
        val rl = RecordingListener()
        rig.receiver(rl, streams = 1).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        server.close(); peer.join(5_000)
        assertEquals(FAILED, rl.finalState)
    }

    @Test fun aChunkThatKeepsFailingItsHashEndsInFailureAfterBoundedRetries() {
        val rig = Rig(1024, "a.mkv" to bytes(13, 2 * 1024))
        val server = rig.server()
        val requests = java.util.concurrent.atomic.AtomicInteger()
        val peer = rig.fakeSender(server) { c ->
            rig.fakeHandshake(c); rig.fakeManifest(c); rig.fakeReadHaves(c); rig.fakeSendTables(c)
            val bad = Frame.Chunk("f0", 0, ByteArray(1024) { 1 })
            c.send(bad)
            runCatching { while (true) { if (c.read() is Frame.ChunkRequest) { requests.incrementAndGet(); c.send(bad) } } }
        }
        val rl = RecordingListener()
        rig.receiver(rl, streams = 1).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        server.close(); peer.join(5_000)
        assertEquals(FAILED, rl.finalState)
        assertTrue(requests.get() in 1..5, "requests: ${requests.get()}")
    }

    @Test fun aManifestWithATraversalPathIsRefusedBeforeAnyHaveIsSent() {
        val rig = Rig(1024, "a.mkv" to bytes(14, 2 * 1024))
        val evil = rig.manifest.copy(files = rig.files.map { it.copy(relativePath = "../evil.mkv") })
        val server = rig.server()
        val reply = java.util.concurrent.atomic.AtomicReference<Frame?>()
        val peer = rig.fakeSender(server) { c ->
            rig.fakeHandshake(c); rig.fakeManifest(c, evil)
            reply.set(c.read())
        }
        val rl = RecordingListener()
        rig.receiver(rl, streams = 1).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        server.close(); peer.join(5_000)
        assertEquals(FAILED, rl.finalState)
        assertTrue(reply.get() is Frame.Error, "peer saw ${reply.get()}")
        assertEquals(0, rig.sinks.getValue("f0").writes.get())
    }

    // (g) source files that change
    @Test fun aSourceThatChangesMidSendIsReportedChangedAndNotVerified() {
        val rig = Rig(1024, "a.mkv" to bytes(15, 6 * 1024), "b.mkv" to bytes(16, 2 * 1024))
        val a = rig.sources.getValue("f0")
        a.onRead = { n -> if (n == 2) a.bytes = a.bytes.copyOf().also { it[5 * 1024 + 3] = (it[5 * 1024 + 3] + 1).toByte() } }
        val sl = RecordingListener(); val rl = RecordingListener()
        rig.transfer(rig.sender(sl, streams = 1), rig.receiver(rl, streams = 1))
        assertTrue("f0" in sl.changed, "sender should flag f0: ${sl.changed}")
        assertTrue("f0" in rl.changed, "receiver should be told: ${rl.changed}")
        assertFalse("f0" in rl.verified)
        assertTrue("f1" in rl.verified)
        assertContentEquals(rig.contents[1], rig.sinks.getValue("f1").data)
    }

    @Test fun aStaleCacheWithUnchangedIdentityIsCaughtByOnTheFlyHashing() {
        val original = bytes(17, 5 * 1024)
        val rig0 = Rig(1024, "a.mkv" to original)
        // Same size, time and fingerprint as the cache entry, but a middle chunk differs.
        val tampered = original.copyOf().also { it[2 * 1024 + 7] = (it[2 * 1024 + 7] + 1).toByte() }
        val src = rig0.sources.getValue("f0")
        val fixed = src.identity()
        val stale = MemSource("f0", tampered, fixedIdentity = fixed)
        val sl = RecordingListener(); val rl = RecordingListener()
        val sender = TransferSender(rig0.manifest, { stale }, { rig0.caches[it] }, sl, 1, 1024L, heartbeatMs = 200, watchdogMs = 10_000)
        rig0.transfer(sender, rig0.receiver(rl, streams = 1))
        assertTrue("f0" in sl.changed)
        assertFalse("f0" in rl.verified)
    }

    // (h) not enough room is refused before any data moves
    @Test fun aManifestLargerThanFreeSpaceIsRefusedBeforeAnyDataFlows() {
        val rig = Rig(1024, "a.mkv" to bytes(18, 10 * 1024))
        val sl = RecordingListener(); val rl = RecordingListener()
        val sender = rig.sender(sl)
        rig.transfer(sender, rig.receiver(rl, freeBytes = 1024))
        assertEquals(FAILED, rl.finalState)
        assertTrue(rl.errors.any { "space" in it.lowercase() }, "errors ${rl.errors}")
        assertEquals(0L, sender.chunksSent.get())
        assertEquals(0, rig.sinks.getValue("f0").writes.get())
        assertTrue(sl.errors.isNotEmpty(), "the sender should learn why")
    }

    // (i) a silent peer is detected by the watchdog and is INTERRUPTED, not FAILED
    @Test fun aSilentPeerTriggersTheWatchdogAndInterruptsTheSession() {
        val rig = Rig(1024, "a.mkv" to bytes(19, 4 * 1024))
        val server = rig.server()
        val peer = rig.fakeSender(server) { c ->
            rig.fakeHandshake(c); rig.fakeManifest(c); rig.fakeReadHaves(c)
            Thread.sleep(6_000) // never sends the chunk tables
        }
        val rl = RecordingListener()
        val start = System.nanoTime()
        rig.receiver(rl, streams = 1, watchdogMs = 400).run("127.0.0.1", server.localPort, rig.clientCtx, rig.token)
        val seconds = (System.nanoTime() - start) / 1e9
        server.close(); peer.interrupt()
        assertTrue(rl.states.contains(INTERRUPTED), "states ${rl.states}")
        assertFalse(rl.states.contains(FAILED))
        assertTrue(seconds < 5.0, "watchdog took $seconds s")
    }

    // Review Focus 1: offsets beyond 4 GiB, one tiny final chunk, real hashing end to end
    @Test fun aFileLargerThanFourGiBTransfersItsLastChunkAndVerifiesEndToEnd() {
        val chunk = 4 * mib
        val size = 4L * 1024 * mib + 3
        val zeroChunk = ByteArray(chunk)
        val bigChunkHash = Sha256.hex(zeroChunk)
        val tailHash = Sha256.hex(ByteArray(3))
        val count = com.admoss.movora.core.chunk.ChunkPlanner.chunkCount(size, chunk.toLong())
        val table = List(count) { if (it == count - 1) tailHash else bigChunkHash }
        val whole = Sha256.newDigest().also { d -> var left = size; while (left > 0) { val n = minOf(left, chunk.toLong()).toInt(); d.update(zeroChunk, 0, n); left -= n } }
        val fileHash = Sha256.toHex(whole.digest())
        val file = ManifestFile("big", "Movies/big.mkv", size, fileHash, FileRole.VIDEO)
        val manifest = TransferManifest("sess-big", MANIFEST_VERSION, listOf(file), emptyList(), listOf(ManifestMovie("big", "big", null, emptyList())))
        val source = ZeroSource(size)
        val cache = com.admoss.movora.core.cache.CachedHash(source.identity(), chunk.toLong(), com.admoss.movora.core.cache.HASH_ALGORITHM_VERSION, fileHash, table)
        val sink = ZeroSink(size)
        val journals = ConcurrentJournals()
        val allButLast = ChunkTracker(count).also { t -> (0 until count - 1).forEach { t.markComplete(it) } }
        journals.save(FileJournal("big", size, fileHash, chunk.toLong(), table, allButLast.toBitmap(), FileState.RECEIVING, "big.mkv", "$fileHash:$size"))

        val rig = Rig(1024, "tiny.mkv" to ByteArray(1)) // only for its TLS identity and helpers
        val sl = RecordingListener(); val rl = RecordingListener()
        val sender = TransferSender(manifest, { source }, { cache }, sl, 1, chunk.toLong(), heartbeatMs = 200, watchdogMs = 60_000)
        val receiver = TransferReceiver({ sink }, journals, { Long.MAX_VALUE / 4 }, rl, 1, heartbeatMs = 200, watchdogMs = 60_000)
        rig.transfer(sender, receiver)
        assertEquals(COMPLETE, rl.finalState, "errors ${rl.errors}")
        assertEquals(1L, sender.chunksSent.get())
        assertEquals(size - 3, sink.lastWriteOffset, "the tail chunk must land at offset size-3")
        assertEquals(listOf("big"), rl.verified.toList())
    }
}

class ZeroSource(private val size: Long) : ChunkSource {
    override fun length() = size
    override fun read(offset: Long, buf: ByteArray, len: Int): Int {
        val n = minOf(len.toLong(), size - offset).toInt()
        if (n <= 0) return -1
        java.util.Arrays.fill(buf, 0, n, 0)
        return n
    }
    override fun identity() = com.admoss.movora.core.cache.SourceIdentity("zero://big", size, 1L, "zero-fingerprint")
}

class ZeroSink(private val size: Long) : ChunkSink {
    @Volatile var lastWriteOffset = -1L
    override fun write(offset: Long, buf: ByteArray, len: Int) {
        for (i in 0 until len) check(buf[i].toInt() == 0) { "non-zero byte written" }
        lastWriteOffset = offset
    }
    override fun flush() {}
    override fun readBack(offset: Long, buf: ByteArray, len: Int): Int {
        val n = minOf(len.toLong(), size - offset).toInt()
        if (n <= 0) return -1
        java.util.Arrays.fill(buf, 0, n, 0)
        return n
    }
}
