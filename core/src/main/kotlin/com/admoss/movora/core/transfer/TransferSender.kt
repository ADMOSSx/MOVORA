package com.admoss.movora.core.transfer

import com.admoss.movora.core.cache.CachedHash
import com.admoss.movora.core.cache.HashCacheRules
import com.admoss.movora.core.cache.SourceIdentity
import com.admoss.movora.core.chunk.ChunkPlanner
import com.admoss.movora.core.chunk.ChunkRange
import com.admoss.movora.core.chunk.DEFAULT_CHUNK_SIZE
import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.ManifestJson
import com.admoss.movora.core.manifest.TransferManifest
import com.admoss.movora.core.security.TlsContexts
import com.admoss.movora.core.security.TokenGate
import com.admoss.movora.core.security.TokenResult
import com.admoss.movora.core.wire.Frame
import java.io.Closeable
import java.io.IOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/**
 * The sending side. Waits for one authenticated receiver, sends the manifest and per-file chunk hash tables,
 * then streams only the chunks the receiver is missing over several TLS connections.
 *
 * Cached hashes are never trusted blindly: they are validated against the file's identity, and every chunk is
 * re-hashed as it is read and compared with the table, so a file that changed is caught while sending.
 */
class TransferSender(
    private val manifest: TransferManifest,
    private val sources: (String) -> ChunkSource,
    private val hashCache: (String) -> CachedHash?,
    private val listener: TransferListener,
    private val streams: Int = 2,
    private val chunkSize: Long = DEFAULT_CHUNK_SIZE,
    private val heartbeatMs: Long = 3000,
    private val watchdogMs: Long = 15000,
) {
    /** Chunk frames sent so far, including re-sends (for tests and metrics). */
    val chunksSent = AtomicLong()
    val bytesSent = AtomicLong()

    /** Test seam: may alter a chunk's bytes after the on-the-fly check, to simulate corruption in transit. */
    @Volatile var corruptChunkForTesting: ((fileId: String, index: Int, data: ByteArray) -> Unit)? = null

    private class Prepared(val table: List<String>, val identity: SourceIdentity, val ranges: List<ChunkRange>)
    private class Work(val fileId: String, val index: Int, val resend: Boolean)

    private val session = SessionTracker(listener)
    private val stop = AtomicBoolean(false)
    private val receiverDone = AtomicBoolean(false)
    private val closeables = CopyOnWriteArrayList<Closeable>()
    private val latch = CountDownLatch(1)
    private val streamToken = ByteArray(16).also { SecureRandom().nextBytes(it) }
    private val work = LinkedBlockingDeque<Work>()
    private val remaining = ConcurrentHashMap<String, AtomicInteger>()
    private val prepared = ConcurrentHashMap<String, Prepared>()
    private val changedFiles: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val firstChunk = AtomicBoolean(false)
    private val extraStreams = AtomicInteger(0)
    private val fileById = manifest.files.associateBy { it.fileId }

    /** Stops sending (pause or cancel). The receiver sees a lost link and can resume later. */
    fun abort() {
        if (!receiverDone.get()) session.apply(TransferEvent.LinkLost)
        finish()
    }

    /** Blocks until the transfer ends: receiver finished, link lost, failure, lockout or [abort]. */
    fun serve(server: SSLServerSocket, gate: TokenGate) {
        require(streams >= 1) { "at least one stream is needed" }
        require(chunkSize in 1..MAX_CHUNK_BYTES.toLong()) { "chunk size must be between 1 and $MAX_CHUNK_BYTES" }
        closeables += server
        TlsContexts.harden(server)
        server.soTimeout = ACCEPT_POLL_MS
        session.apply(TransferEvent.HotspotReady)
        try {
            val control = acceptControl(server, gate) ?: return
            runSession(server, control)
            latch.await()
        } finally {
            finish()
        }
        if (receiverDone.get()) {
            session.apply(TransferEvent.AllBytesReceived)
            session.apply(TransferEvent.AllVerified)
        }
    }

    // ---- connection setup

    private fun acceptControl(server: SSLServerSocket, gate: TokenGate): Conn? {
        while (!stop.get()) {
            val raw = try {
                server.accept()
            } catch (e: SocketTimeoutException) {
                continue
            } catch (e: IOException) {
                return null
            }
            val ssl = raw as SSLSocket
            try {
                TlsContexts.harden(ssl)
                ssl.soTimeout = watchdogMs.toInt()
                ssl.startHandshake()
                val conn = Conn(ssl)
                val hello = conn.read()
                if (hello !is Frame.Hello || hello.version != PROTOCOL_VERSION) {
                    runCatching { conn.send(Frame.Error("E_PROTOCOL", "unsupported protocol")) }
                    conn.close()
                    continue
                }
                val auth = conn.read()
                if (auth !is Frame.AuthToken) {
                    runCatching { conn.send(Frame.Error("E_PROTOCOL", "pairing code expected")) }
                    conn.close()
                    continue
                }
                when (gate.verify(auth.token)) {
                    TokenResult.Accepted -> {
                        closeables += conn
                        return conn
                    }
                    TokenResult.Rejected -> {
                        runCatching { conn.send(Frame.Error("E_AUTH", "pairing code rejected")) }
                        conn.close()
                    }
                    TokenResult.LockedOut -> {
                        runCatching { conn.send(Frame.Error("E_LOCKED", "too many wrong pairing codes")) }
                        conn.close()
                        fail("Too many wrong pairing codes: sharing stopped. Start again to get a new QR code.")
                        return null
                    }
                }
            } catch (e: IOException) {
                runCatching { ssl.close() } // a failed handshake (for example TLS 1.2) must not stop us serving
            }
        }
        return null
    }

    private fun runSession(server: SSLServerSocket, control: Conn) {
        session.apply(TransferEvent.PeerConnected)
        startHeartbeats(control)
        try {
            control.send(Frame.Hello(PROTOCOL_VERSION, chunkSize.toInt()))
            control.send(Frame.StreamJoin(streamToken))
            control.send(Frame.Manifest(ManifestJson.encode(manifest)))

            val haves = HashMap<String, ByteArray>()
            for (f in manifest.files) {
                val frame = control.readSkippingHeartbeats()
                if (frame is Frame.Error) {
                    fail("The receiver refused the transfer: ${frame.message}")
                    return
                }
                if (frame !is Frame.Have || frame.fileId != f.fileId) throw ProtocolException("expected the chunk list for ${f.fileId}")
                val count = ChunkPlanner.chunkCount(f.sizeBytes, chunkSize)
                if (frame.bitmap.size != ChunkTracker.bitmapSize(count)) throw ProtocolException("bad chunk list for ${f.fileId}")
                haves[f.fileId] = frame.bitmap
            }

            for (f in manifest.files) {
                val p = prepare(f)
                if (p == null) {
                    changedFiles += f.fileId
                    control.send(Frame.FileChanged(f.fileId))
                    listener.onFileChanged(f.fileId)
                } else {
                    prepared[f.fileId] = p
                    control.send(Frame.ChunkTable(f.fileId, p.table))
                }
            }

            for (f in manifest.files) {
                val p = prepared[f.fileId] ?: continue
                val missing = ChunkTracker.fromBitmap(haves.getValue(f.fileId), p.ranges.size).missing()
                remaining[f.fileId] = AtomicInteger(missing.size)
                missing.forEach { work.addLast(Work(f.fileId, it, resend = false)) }
                if (missing.isEmpty()) control.send(Frame.FileDone(f.fileId, f.sha256))
            }
        } catch (e: ProtocolException) {
            fail("protocol error: ${e.message}")
            return
        } catch (e: IllegalArgumentException) {
            fail("invalid data from the receiver: ${e.message}")
            return
        } catch (e: IOException) {
            linkLost()
            return
        }
        startControlReader(control)
        startWorker(control, isControl = true)
        startExtraStreamAcceptor(server)
    }

    /** Validates the cached hashes against the file's identity, or hashes the file now. Null when the file changed. */
    private fun prepare(f: ManifestFile): Prepared? {
        val src = sources(f.fileId)
        val identity = src.identity()
        if (src.length() != f.sizeBytes) return null
        val ranges = ChunkPlanner.plan(f.sizeBytes, chunkSize)
        val cached = hashCache(f.fileId)
        val table = if (cached != null && HashCacheRules.isValid(cached, identity, chunkSize) && cached.fileSha256 == f.sha256) {
            cached.chunkSha256
        } else {
            computeTable(src, f, ranges) ?: return null
        }
        return Prepared(table, identity, ranges)
    }

    private fun computeTable(src: ChunkSource, f: ManifestFile, ranges: List<ChunkRange>): List<String>? {
        val buf = ByteArray(chunkSize.toInt())
        val whole = Sha256.newDigest()
        val table = ArrayList<String>(ranges.size)
        for (r in ranges) {
            if (src.read(r.offset, buf, r.length) != r.length) return null
            whole.update(buf, 0, r.length)
            table += Sha256.hex(buf, 0, r.length)
        }
        return if (Sha256.toHex(whole.digest()) == f.sha256) table else null
    }

    // ---- threads

    private fun startHeartbeats(control: Conn) {
        thread(isDaemon = true, name = "movora-send-heartbeat") {
            while (!stop.get()) {
                try {
                    Thread.sleep(heartbeatMs)
                    if (!stop.get()) control.send(Frame.Heartbeat)
                } catch (e: IOException) {
                    return@thread
                } catch (e: InterruptedException) {
                    return@thread
                }
            }
        }
    }

    private fun startControlReader(control: Conn) {
        thread(isDaemon = true, name = "movora-send-control") {
            try {
                while (!stop.get()) {
                    when (val f = control.read()) {
                        is Frame.ChunkRequest -> requeue(f)
                        is Frame.AllDone -> {
                            receiverDone.set(true)
                            finish()
                            return@thread
                        }
                        is Frame.Error -> {
                            fail("The receiver reported: ${f.message}")
                            return@thread
                        }
                        else -> Unit
                    }
                }
            } catch (e: IOException) {
                if (!stop.get()) linkLost()
            }
        }
    }

    private fun requeue(f: Frame.ChunkRequest) {
        val p = prepared[f.fileId] ?: return
        if (f.fileId in changedFiles || f.index !in p.ranges.indices) return
        work.addFirst(Work(f.fileId, f.index, resend = true))
    }

    private fun startExtraStreamAcceptor(server: SSLServerSocket) {
        if (streams <= 1) return
        thread(isDaemon = true, name = "movora-send-accept") {
            while (!stop.get()) {
                val raw = try {
                    server.accept()
                } catch (e: SocketTimeoutException) {
                    continue
                } catch (e: IOException) {
                    return@thread
                }
                val ssl = raw as SSLSocket
                try {
                    TlsContexts.harden(ssl)
                    ssl.soTimeout = watchdogMs.toInt()
                    ssl.startHandshake()
                    val conn = Conn(ssl)
                    val hello = conn.read()
                    val join = conn.read()
                    val ok = hello is Frame.Hello && join is Frame.StreamJoin &&
                        MessageDigest.isEqual(join.streamToken, streamToken) && extraStreams.incrementAndGet() <= streams - 1
                    if (!ok) {
                        conn.close()
                        continue
                    }
                    ssl.soTimeout = 0
                    closeables += conn
                    startWorker(conn, isControl = false)
                } catch (e: IOException) {
                    runCatching { ssl.close() }
                }
            }
        }
    }

    private fun startWorker(conn: Conn, isControl: Boolean) {
        thread(isDaemon = true, name = "movora-send-worker") {
            val buf = ByteArray(chunkSize.toInt())
            try {
                while (!stop.get()) {
                    val item = work.poll(100, TimeUnit.MILLISECONDS) ?: continue
                    try {
                        sendOne(conn, item, buf)
                    } catch (e: IOException) {
                        work.addFirst(item) // another stream can still deliver it
                        throw e
                    }
                }
            } catch (e: IOException) {
                if (isControl && !stop.get()) linkLost()
            } catch (e: InterruptedException) {
                // finishing
            }
        }
    }

    private fun sendOne(conn: Conn, item: Work, buf: ByteArray) {
        val prep = prepared.getValue(item.fileId)
        if (item.fileId in changedFiles) {
            if (!item.resend) chunkDone(conn, item.fileId)
            return
        }
        val range = prep.ranges[item.index]
        val src = sources(item.fileId)
        val complete = src.read(range.offset, buf, range.length) == range.length
        val matches = complete && HashCacheRules.checkChunk(prep.table, item.index, Sha256.hex(buf, 0, range.length)) == com.admoss.movora.core.cache.ChunkCheck.Match
        if (!matches) {
            markChanged(conn, item.fileId)
            if (!item.resend) chunkDone(conn, item.fileId)
            return
        }
        val data = if (range.length == buf.size) buf else buf.copyOf(range.length)
        corruptChunkForTesting?.invoke(item.fileId, item.index, data)
        conn.send(Frame.Chunk(item.fileId, item.index, data))
        chunksSent.incrementAndGet()
        bytesSent.addAndGet(range.length.toLong())
        if (firstChunk.compareAndSet(false, true)) session.apply(TransferEvent.BytesFlowing)
        if (!item.resend) chunkDone(conn, item.fileId)
    }

    private fun markChanged(conn: Conn, fileId: String) {
        if (changedFiles.add(fileId)) {
            listener.onFileChanged(fileId)
            conn.send(Frame.FileChanged(fileId))
        }
    }

    private fun chunkDone(conn: Conn, fileId: String) {
        val left = remaining.getValue(fileId).decrementAndGet()
        if (left == 0 && fileId !in changedFiles) {
            val prep = prepared.getValue(fileId)
            if (sources(fileId).identity() != prep.identity) {
                markChanged(conn, fileId) // re-stat at the end: the file moved under us
            } else {
                conn.send(Frame.FileDone(fileId, fileById.getValue(fileId).sha256))
            }
        }
    }

    // ---- ending

    private fun linkLost() {
        if (!receiverDone.get()) session.apply(TransferEvent.LinkLost)
        finish()
    }

    private fun fail(message: String) {
        listener.onError(message)
        session.apply(TransferEvent.Failure(message))
        finish()
    }

    private fun finish() {
        stop.set(true)
        latch.countDown()
        closeables.forEach { runCatching { it.close() } }
    }

    private companion object {
        const val ACCEPT_POLL_MS = 500
    }
}
