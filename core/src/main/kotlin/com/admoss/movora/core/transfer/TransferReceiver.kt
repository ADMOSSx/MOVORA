package com.admoss.movora.core.transfer

import com.admoss.movora.core.chunk.ChunkPlanner
import com.admoss.movora.core.chunk.ChunkRange
import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.ManifestFormatException
import com.admoss.movora.core.manifest.ManifestJson
import com.admoss.movora.core.manifest.ManifestValidator
import com.admoss.movora.core.manifest.ManifestVerdict
import com.admoss.movora.core.manifest.NameSanitizer
import com.admoss.movora.core.manifest.TransferManifest
import com.admoss.movora.core.security.TlsContexts
import com.admoss.movora.core.storage.JournalStore
import com.admoss.movora.core.wire.Frame
import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ProtocolException
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/**
 * The receiving side. Treats the sender as untrusted: the manifest is validated, every chunk is hashed against the
 * sender's table before it is written, a chunk is recorded as complete only after it is flushed to storage, and each
 * file's whole-file SHA-256 is checked against the manifest after its last chunk arrives.
 */
class TransferReceiver(
    private val sinks: (ManifestFile) -> ChunkSink,
    private val journals: JournalStore,
    private val freeBytes: () -> Long,
    private val listener: TransferListener,
    private val streams: Int = 2,
    private val heartbeatMs: Long = 3000,
    private val watchdogMs: Long = 15000,
    private val flushEveryChunks: Int = 8,
    /** Called as soon as the manifest is decoded, before journals are read, so the caller can bind storage to its session id. */
    private val onManifestDecoded: (TransferManifest) -> Unit = {},
    /** Creates the TCP connection. On Android this uses the joined hotspot network's socket factory. */
    private val connect: (host: String, port: Int) -> Socket = { host, port ->
        Socket().also { it.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS) }
    },
) {
    private class RecvFile(
        val file: ManifestFile,
        val table: List<String>,
        val ranges: List<ChunkRange>,
        val tracker: ChunkTracker,
        val sink: ChunkSink,
        var journal: FileJournal,
    ) {
        val pending = ArrayList<Int>()
        val retries = HashMap<Int, Int>()
        var chunksComplete = false
        var finished = false
        var changed = false
    }

    private val session = SessionTracker(listener)
    private val ended = AtomicBoolean(false)
    private val closeables = CopyOnWriteArrayList<Closeable>()
    private val latch = CountDownLatch(1)
    private val states = java.util.concurrent.ConcurrentHashMap<String, RecvFile>()
    private val verifier = Executors.newSingleThreadExecutor { r -> Thread(r, "movora-verify").also { it.isDaemon = true } }
    private val doneBytes = AtomicLong()
    private val awaitingChunks = AtomicInteger()
    private val remainingFiles = AtomicInteger()
    private val anyFailed = AtomicBoolean(false)
    private val firstChunk = AtomicBoolean(false)
    @Volatile private var control: Conn? = null
    @Volatile private var totalBytes = 0L
    @Volatile private var manifestIds: Set<String> = emptySet()

    /** The chunk size the sender chose; 0 until the connection is established. */
    @Volatile var chunkSizeBytes: Int = 0
        private set

    /** Stops receiving (pause or cancel). Progress is flushed and recorded, so the session can be resumed. */
    fun abort() = linkLost()

    /** Blocks until the transfer ends. Results are reported through the listener. */
    fun run(host: String, port: Int, tls: SSLContext, token: ByteArray) {
        try {
            runSession(host, port, tls, token)
            latch.await()
        } catch (e: ProtocolException) {
            fatal("protocol error: ${e.message}")
        } catch (e: IOException) {
            linkLost()
        } catch (e: IllegalArgumentException) {
            fatal("invalid data from the sender: ${e.message}")
        } finally {
            shutdown()
            verifier.shutdown()
            verifier.awaitTermination(30, TimeUnit.MINUTES)
        }
    }

    private fun runSession(host: String, port: Int, tls: SSLContext, token: ByteArray) {
        val ctl = try {
            openStream(host, port, tls)
        } catch (e: IOException) {
            fatal("Could not open a secure connection to the sender: ${e.message}")
            return
        }
        control = ctl
        thread(isDaemon = true, name = "movora-recv-heartbeat") {
            while (!ended.get()) {
                try {
                    Thread.sleep(heartbeatMs)
                    if (!ended.get()) ctl.send(Frame.Heartbeat)
                } catch (e: IOException) {
                    return@thread
                } catch (e: InterruptedException) {
                    return@thread
                }
            }
        }
        ctl.send(Frame.Hello(PROTOCOL_VERSION, 0))
        ctl.send(Frame.AuthToken(token))
        val chunkSize: Long = when (val reply = ctl.readSkippingHeartbeats()) {
            is Frame.Error -> { fatal("The sender refused the connection: ${reply.message}"); return }
            is Frame.Hello -> {
                if (reply.version != PROTOCOL_VERSION || reply.chunkSize !in 1..MAX_CHUNK_BYTES) throw ProtocolException("unsupported protocol parameters")
                chunkSizeBytes = reply.chunkSize
                reply.chunkSize.toLong()
            }
            else -> throw ProtocolException("expected a hello from the sender")
        }
        val streamToken = (ctl.readSkippingHeartbeats() as? Frame.StreamJoin)?.streamToken ?: throw ProtocolException("expected a stream token")
        val manifestFrame = ctl.readSkippingHeartbeats()
        if (manifestFrame is Frame.Error) { fatal("The sender reported: ${manifestFrame.message}"); return }
        if (manifestFrame !is Frame.Manifest) throw ProtocolException("expected the manifest")
        val manifest = try {
            ManifestJson.decode(manifestFrame.json)
        } catch (e: ManifestFormatException) {
            reject(ctl, "E_MANIFEST", "The manifest could not be read: ${e.message}")
            return
        }
        onManifestDecoded(manifest)

        // What an earlier, interrupted session already holds (matching size, hash and chunk size only).
        val resumable = HashMap<String, FileJournal>()
        val resumeTrackers = HashMap<String, ChunkTracker>()
        var resumedBytes = 0L
        for (f in manifest.files) {
            val j = journals.load(f.fileId) ?: continue
            if (j.fileSha256 != f.sha256 || j.sizeBytes != f.sizeBytes || j.chunkSize != chunkSize || j.state == FileState.FAILED) continue
            val count = ChunkPlanner.chunkCount(f.sizeBytes, chunkSize)
            val t = try {
                if (j.state == FileState.COMMITTED) ChunkTracker(count).also { tr -> (0 until count).forEach(tr::markComplete) }
                else ChunkTracker.fromBitmap(j.completedBitmap, count)
            } catch (e: IllegalArgumentException) {
                continue
            }
            resumable[f.fileId] = j
            resumeTrackers[f.fileId] = t
            resumedBytes += minOf(f.sizeBytes, t.completedCount.toLong() * chunkSize)
        }
        val verdict = ManifestValidator.validate(manifest, freeBytes() + resumedBytes)
        if (verdict is ManifestVerdict.Rejected) {
            reject(ctl, "E_MANIFEST", verdict.reason)
            return
        }
        manifestIds = manifest.files.map { it.fileId }.toSet()
        totalBytes = manifest.files.sumOf { it.sizeBytes }
        session.apply(TransferEvent.PeerConnected)

        for (f in manifest.files) ctl.send(Frame.Have(f.fileId, resumeTrackers[f.fileId]?.toBitmap() ?: ChunkTracker(ChunkPlanner.chunkCount(f.sizeBytes, chunkSize)).toBitmap()))

        val tables = HashMap<String, List<String>>()
        val changedFromStart = HashSet<String>()
        repeat(manifest.files.size) {
            when (val fr = ctl.readSkippingHeartbeats()) {
                is Frame.ChunkTable -> {
                    val f = manifest.files.firstOrNull { it.fileId == fr.fileId } ?: throw ProtocolException("chunk list for an unknown file")
                    if (fr.fileId in tables || fr.fileId in changedFromStart) throw ProtocolException("duplicate chunk list")
                    if (fr.hashes.size != ChunkPlanner.chunkCount(f.sizeBytes, chunkSize) || !fr.hashes.all { HEX64.matches(it) }) throw ProtocolException("bad chunk list")
                    tables[fr.fileId] = fr.hashes
                }
                is Frame.FileChanged -> {
                    if (fr.fileId !in manifestIds) throw ProtocolException("change report for an unknown file")
                    changedFromStart += fr.fileId
                }
                is Frame.Error -> { fatal("The sender reported: ${fr.message}"); return }
                else -> throw ProtocolException("expected a chunk list")
            }
        }

        var done = 0L
        var needsVerdict = 0
        var awaiting = 0
        val toVerifyNow = ArrayList<RecvFile>()
        for (f in manifest.files) {
            val count = ChunkPlanner.chunkCount(f.sizeBytes, chunkSize)
            val prior = resumable[f.fileId]
            if (prior != null && prior.state == FileState.COMMITTED) { done += f.sizeBytes; continue } // already in the library
            needsVerdict++
            if (f.fileId in changedFromStart) {
                listener.onFileChanged(f.fileId)
                continue
            }
            val table = tables.getValue(f.fileId)
            val sameTable = prior != null && prior.chunkSha256 == table
            val tracker = if (sameTable) resumeTrackers.getValue(f.fileId) else ChunkTracker(count)
            val sink = try { sinks(f) } catch (e: IOException) { fatal("storage error: ${e.message}"); return }
            val ranges = ChunkPlanner.plan(f.sizeBytes, chunkSize)
            val journal = FileJournal(
                f.fileId, f.sizeBytes, f.sha256, chunkSize, table, tracker.toBitmap(), FileState.RECEIVING,
                NameSanitizer.sanitize(f.relativePath.substringAfterLast('/')), "${f.sha256}:${f.sizeBytes}",
            )
            journals.save(journal)
            val rf = RecvFile(f, table, ranges, tracker, sink, journal)
            states[f.fileId] = rf
            done += ranges.filter { tracker.isComplete(it.index) }.sumOf { it.length.toLong() }
            if (tracker.isDone) { rf.chunksComplete = true; toVerifyNow += rf } else awaiting++
        }
        doneBytes.set(done)
        remainingFiles.set(needsVerdict)
        awaitingChunks.set(awaiting)
        listener.onBytes(totalBytes, done)

        if (streams > 1) {
            repeat(streams - 1) {
                try {
                    val extra = openStream(host, port, tls)
                    extra.socket.soTimeout = 0
                    extra.send(Frame.Hello(PROTOCOL_VERSION, 0))
                    extra.send(Frame.StreamJoin(streamToken))
                    startReader(extra, isControl = false)
                } catch (e: IOException) {
                    // fewer streams only means less speed; the control stream still carries data
                }
            }
        }
        startReader(ctl, isControl = true)
        if (awaiting == 0) session.apply(TransferEvent.AllBytesReceived)
        toVerifyNow.forEach { rf -> verifier.submit { verify(rf) } }
        manifest.files.filter { it.fileId in changedFromStart }.forEach { fileFinished() }
        if (needsVerdict == 0) {
            session.apply(TransferEvent.AllBytesReceived)
            complete()
        }
    }

    private fun openStream(host: String, port: Int, tls: SSLContext): Conn {
        val plain = connect(host, port)
        val ssl = try {
            val s = tls.socketFactory.createSocket(plain, host, port, true) as SSLSocket
            TlsContexts.harden(s)
            s.soTimeout = watchdogMs.toInt()
            s.startHandshake()
            s
        } catch (e: IOException) {
            runCatching { plain.close() }
            throw e
        }
        return Conn(ssl).also { closeables += it }
    }

    // ---- reading frames

    private fun startReader(conn: Conn, isControl: Boolean) {
        thread(isDaemon = true, name = "movora-recv-reader") {
            try {
                while (!ended.get()) {
                    val frame = try {
                        conn.read()
                    } catch (e: SocketTimeoutException) {
                        if (isControl) { linkLost(); return@thread } else continue
                    }
                    handle(frame)
                }
            } catch (e: ProtocolException) {
                fatal("protocol error: ${e.message}")
            } catch (e: IOException) {
                if (isControl) linkLost()
            }
        }
    }

    private fun handle(frame: Frame) {
        when (frame) {
            is Frame.Chunk -> onChunk(frame)
            is Frame.FileChanged -> onSenderReportedChange(frame.fileId)
            is Frame.FileDone, is Frame.Heartbeat -> Unit
            is Frame.Error -> fatal("The sender reported: ${frame.message}")
            else -> fatal("protocol violation: unexpected ${frame::class.simpleName}")
        }
    }

    private fun onChunk(f: Frame.Chunk) {
        val rf = states[f.fileId]
        if (rf == null) {
            if (f.fileId !in manifestIds) fatal("protocol violation: chunk for an unknown file")
            return // a file that is already complete or reported changed
        }
        if (f.index < 0 || f.index >= rf.ranges.size) {
            fatal("protocol violation: chunk ${f.index} is outside ${rf.file.fileId}")
            return
        }
        synchronized(rf) {
            if (rf.finished || rf.changed || rf.tracker.isComplete(f.index) || f.index in rf.pending) return // duplicate or late
        }
        val range = rf.ranges[f.index]
        if (f.data.size != range.length || Sha256.hex(f.data) != rf.table[f.index]) {
            onBadChunk(rf, f.index)
            return
        }
        try {
            rf.sink.write(range.offset, f.data, range.length)
        } catch (e: IOException) {
            fatal("storage error: ${e.message}")
            return
        }
        if (firstChunk.compareAndSet(false, true)) session.apply(TransferEvent.BytesFlowing)
        synchronized(rf) {
            if (rf.tracker.isComplete(f.index) || f.index in rf.pending) return
            rf.pending += f.index
            if (rf.pending.size >= flushEveryChunks || rf.tracker.completedCount + rf.pending.size == rf.ranges.size) flushLocked(rf)
        }
    }

    private fun onBadChunk(rf: RecvFile, index: Int) {
        val attempts = synchronized(rf) { (rf.retries[index] ?: 0) + 1 }.also { n -> synchronized(rf) { rf.retries[index] = n } }
        if (attempts > MAX_CHUNK_RETRIES) {
            fatal("Chunk $index of ${rf.file.relativePath} kept failing its check")
            return
        }
        try {
            control?.send(Frame.ChunkRequest(rf.file.fileId, index))
        } catch (e: IOException) {
            linkLost()
        }
    }

    private fun onSenderReportedChange(fileId: String) {
        val rf = states[fileId] ?: return
        val firstTime = synchronized(rf) {
            if (rf.finished || rf.changed) false else {
                rf.changed = true
                rf.finished = true
                journals.save(rf.journal.copy(state = FileState.FAILED))
                true
            }
        }
        if (!firstTime) return
        listener.onFileChanged(fileId)
        if (!rf.chunksComplete) {
            rf.chunksComplete = true
            if (awaitingChunks.decrementAndGet() == 0) session.apply(TransferEvent.AllBytesReceived)
        }
        fileFinished()
    }

    /** Called with the file's lock held. */
    private fun flushLocked(rf: RecvFile) {
        try {
            rf.sink.flush()
        } catch (e: IOException) {
            fatal("storage error: ${e.message}")
            return
        }
        var bytes = 0L
        for (i in rf.pending) {
            rf.tracker.markComplete(i)
            bytes += rf.ranges[i].length
        }
        rf.pending.clear()
        rf.journal = rf.journal.copy(completedBitmap = rf.tracker.toBitmap())
        journals.save(rf.journal)
        listener.onBytes(totalBytes, doneBytes.addAndGet(bytes))
        if (rf.tracker.isDone && !rf.chunksComplete) {
            rf.chunksComplete = true
            if (awaitingChunks.decrementAndGet() == 0) session.apply(TransferEvent.AllBytesReceived)
            verifier.submit { verify(rf) }
        }
    }

    // ---- whole-file verification

    private fun verify(rf: RecvFile) {
        val ok = try { wholeFileMatches(rf) } catch (e: IOException) { false }
        synchronized(rf) {
            rf.finished = true
            rf.journal = rf.journal.copy(state = if (ok) FileState.VERIFYING else FileState.FAILED)
            journals.save(rf.journal)
        }
        if (ok) {
            listener.onFileVerified(rf.file.fileId)
        } else {
            anyFailed.set(true)
            listener.onError("${rf.file.relativePath} failed the final SHA-256 check")
        }
        fileFinished()
    }

    private fun wholeFileMatches(rf: RecvFile): Boolean {
        val digest = Sha256.newDigest()
        val buf = ByteArray(VERIFY_BUFFER)
        var offset = 0L
        val size = rf.file.sizeBytes
        while (offset < size) {
            val want = minOf(buf.size.toLong(), size - offset).toInt()
            if (rf.sink.readBack(offset, buf, want) != want) return false
            digest.update(buf, 0, want)
            offset += want
        }
        return Sha256.toHex(digest.digest()) == rf.file.sha256
    }

    private fun fileFinished() {
        if (remainingFiles.decrementAndGet() == 0) complete()
    }

    // ---- ending

    private fun complete() {
        if (!ended.compareAndSet(false, true)) return
        if (anyFailed.get()) {
            listener.onError("One or more files failed verification")
            session.apply(TransferEvent.Failure("verification failed"))
        } else {
            session.apply(TransferEvent.AllVerified)
        }
        runCatching { control?.send(Frame.AllDone) }
        shutdown()
    }

    private fun fatal(message: String) {
        if (!ended.compareAndSet(false, true)) return
        flushAllQuietly()
        listener.onError(message)
        session.apply(TransferEvent.Failure(message))
        shutdown()
    }

    private fun linkLost() {
        if (!ended.compareAndSet(false, true)) return
        flushAllQuietly()
        session.apply(TransferEvent.LinkLost)
        if (session.state == SessionState.PREPARING) session.apply(TransferEvent.Failure("The connection was lost before the transfer started"))
        shutdown()
    }

    private fun reject(ctl: Conn, code: String, reason: String) {
        runCatching { ctl.send(Frame.Error(code, reason)) }
        fatal(reason)
    }

    /** Writes out and records every chunk that was received but not yet recorded, so a resume does not repeat it. */
    private fun flushAllQuietly() {
        for (rf in states.values) {
            synchronized(rf) {
                if (rf.pending.isNotEmpty() && !rf.finished) {
                    try {
                        rf.sink.flush()
                        rf.pending.forEach { rf.tracker.markComplete(it) }
                        rf.pending.clear()
                        rf.journal = rf.journal.copy(completedBitmap = rf.tracker.toBitmap())
                        journals.save(rf.journal)
                    } catch (e: Exception) {
                        // best effort: unflushed chunks are simply received again
                    }
                }
            }
        }
    }

    private fun shutdown() {
        latch.countDown()
        closeables.forEach { runCatching { it.close() } }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5000
        const val MAX_CHUNK_RETRIES = 3
        const val VERIFY_BUFFER = 1024 * 1024
        val HEX64 = Regex("^[0-9a-f]{64}$")
    }
}
