package com.admoss.movora.core.transfer

import com.admoss.movora.core.cache.CachedHash
import com.admoss.movora.core.cache.HASH_ALGORITHM_VERSION
import com.admoss.movora.core.cache.HashCacheRules
import com.admoss.movora.core.cache.SourceIdentity
import com.admoss.movora.core.chunk.ChunkPlanner
import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.manifest.FileRole
import com.admoss.movora.core.manifest.MANIFEST_VERSION
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.ManifestJson
import com.admoss.movora.core.manifest.ManifestMovie
import com.admoss.movora.core.manifest.TransferManifest
import com.admoss.movora.core.security.TestCerts
import com.admoss.movora.core.security.TlsContexts
import com.admoss.movora.core.security.TokenGate
import com.admoss.movora.core.storage.JournalStore
import com.admoss.movora.core.wire.Frame
import com.admoss.movora.core.wire.FrameCodec
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

class MemSource(val id: String, var bytes: ByteArray, private val mtime: Long = 1L, private val fixedIdentity: SourceIdentity? = null) : ChunkSource {
    private val readCount = AtomicInteger()
    @Volatile var onRead: ((Int) -> Unit)? = null

    override fun length(): Long = bytes.size.toLong()

    override fun read(offset: Long, buf: ByteArray, len: Int): Int {
        onRead?.invoke(readCount.incrementAndGet())
        val o = offset.toInt()
        val n = minOf(len, bytes.size - o)
        if (n <= 0) return -1
        System.arraycopy(bytes, o, buf, 0, n)
        return n
    }

    override fun identity(): SourceIdentity = fixedIdentity ?: SourceIdentity(
        "mem://$id", bytes.size.toLong(), mtime,
        HashCacheRules.fingerprint(bytes.copyOfRange(0, minOf(65536, bytes.size)), bytes.copyOfRange(maxOf(0, bytes.size - 65536), bytes.size)),
    )
}

class MemSink(size: Int) : ChunkSink {
    val data = ByteArray(size)
    val writes = AtomicInteger()
    @Volatile var onWrite: ((Int) -> Unit)? = null

    override fun write(offset: Long, buf: ByteArray, len: Int) {
        System.arraycopy(buf, 0, data, offset.toInt(), len)
        val n = writes.incrementAndGet()
        onWrite?.invoke(n)
    }

    override fun flush() {}

    override fun readBack(offset: Long, buf: ByteArray, len: Int): Int {
        val o = offset.toInt()
        val n = minOf(len, data.size - o)
        if (n <= 0) return -1
        System.arraycopy(data, o, buf, 0, n)
        return n
    }
}

class ConcurrentJournals : JournalStore {
    val map = ConcurrentHashMap<String, FileJournal>()
    override fun save(j: FileJournal) { map[j.fileId] = j }
    override fun load(fileId: String): FileJournal? = map[fileId]
}

class RecordingListener : TransferListener {
    val states = CopyOnWriteArrayList<SessionState>()
    val verified = CopyOnWriteArrayList<String>()
    val changed = CopyOnWriteArrayList<String>()
    val errors = CopyOnWriteArrayList<String>()
    @Volatile var lastDone = 0L
    @Volatile var lastTotal = 0L

    override fun onState(s: SessionState) { states += s }
    override fun onBytes(total: Long, done: Long) { lastTotal = total; lastDone = done }
    override fun onFileVerified(fileId: String) { verified += fileId }
    override fun onFileChanged(fileId: String) { changed += fileId }
    override fun onError(message: String) { errors += message }
    val finalState: SessionState? get() = states.lastOrNull()
}

class FakeConn(ssl: SSLSocket) {
    val socket = ssl
    private val input = BufferedInputStream(ssl.inputStream)
    private val output = BufferedOutputStream(ssl.outputStream)
    fun send(f: Frame) = FrameCodec.write(output, f)
    fun read(): Frame = FrameCodec.read(input)
}

/** Builds a manifest, sources, sinks and caches for a set of (name, bytes) files. */
class Rig(val chunk: Int, vararg specs: Pair<String, ByteArray>) {
    val ids = specs.indices.map { "f$it" }
    val contents = specs.map { it.second }
    val files = specs.mapIndexed { i, (name, bytes) -> ManifestFile(ids[i], "Movies/$name", bytes.size.toLong(), Sha256.hex(bytes), FileRole.VIDEO) }
    val manifest = TransferManifest(
        "sess-1", MANIFEST_VERSION, files, emptyList(),
        files.mapIndexed { i, f -> ManifestMovie(specs[i].first.substringBeforeLast('.'), f.fileId, null, emptyList()) },
    )
    val sources: Map<String, MemSource> = specs.mapIndexed { i, (_, b) -> ids[i] to MemSource(ids[i], b.copyOf()) }.toMap()
    val sinks: Map<String, MemSink> = files.associate { it.fileId to MemSink(it.sizeBytes.toInt()) }
    val journals = ConcurrentJournals()
    val caches: Map<String, CachedHash> = ids.associateWith { cacheFor(it) }
    val cert = TestCerts.load("certA")
    val token = ByteArray(16) { (it + 1).toByte() }
    val clientCtx = TlsContexts.client(cert.spkiSha256)
    val totalChunks = files.sumOf { ChunkPlanner.chunkCount(it.sizeBytes, chunk.toLong()) }

    private fun cacheFor(id: String): CachedHash {
        val src = sources.getValue(id)
        val bytes = src.bytes
        val table = ChunkPlanner.plan(bytes.size.toLong(), chunk.toLong()).map { Sha256.hex(bytes, it.offset.toInt(), it.length) }
        return CachedHash(src.identity(), chunk.toLong(), HASH_ALGORITHM_VERSION, Sha256.hex(bytes), table)
    }

    fun server(): SSLServerSocket =
        TlsContexts.server(cert).serverSocketFactory.createServerSocket(0, 50, InetAddress.getLoopbackAddress()) as SSLServerSocket

    fun sender(listener: TransferListener, streams: Int = 2, watchdogMs: Long = 10_000) =
        TransferSender(manifest, { sources.getValue(it) }, { caches[it] }, listener, streams, chunk.toLong(), heartbeatMs = 200, watchdogMs = watchdogMs)

    fun receiver(listener: TransferListener, streams: Int = 2, freeBytes: Long = Long.MAX_VALUE / 4, watchdogMs: Long = 10_000) =
        TransferReceiver({ sinks.getValue(it.fileId) }, journals, { freeBytes }, listener, streams, heartbeatMs = 200, watchdogMs = watchdogMs)

    /** Runs a real sender and receiver against each other; returns when both are finished. */
    fun transfer(sender: TransferSender, receiver: TransferReceiver, token: ByteArray = this.token, server: SSLServerSocket = server()) {
        val t = thread(isDaemon = true) { sender.serve(server, TokenGate(token)) }
        try {
            receiver.run("127.0.0.1", server.localPort, clientCtx, token)
        } finally {
            t.join(15_000)
            server.close()
        }
    }

    fun assertAllFilesIdentical(assertEq: (ByteArray, ByteArray, String) -> Unit) {
        ids.forEachIndexed { i, id -> assertEq(contents[i], sinks.getValue(id).data, id) }
    }

    // ---- scripted peer for hostile/odd-behaviour tests
    fun fakeSender(server: SSLServerSocket, scenario: (FakeConn) -> Unit): Thread = thread(isDaemon = true) {
        try {
            val ssl = server.accept() as SSLSocket
            TlsContexts.harden(ssl)
            ssl.soTimeout = 15_000
            ssl.startHandshake()
            scenario(FakeConn(ssl))
        } catch (e: Throwable) { /* the scenario's assertions are made through recorded state */ }
    }

    fun fakeHandshake(c: FakeConn) {
        c.read() as Frame.Hello
        c.read() as Frame.AuthToken
        c.send(Frame.Hello(1, chunk))
        c.send(Frame.StreamJoin(ByteArray(16) { 7 }))
    }

    fun fakeManifest(c: FakeConn, m: TransferManifest = manifest) = c.send(Frame.Manifest(ManifestJson.encode(m)))

    fun fakeReadHaves(c: FakeConn): List<Frame.Have> = files.map { c.read() as Frame.Have }

    fun fakeSendTables(c: FakeConn) = files.forEachIndexed { i, f -> c.send(Frame.ChunkTable(f.fileId, caches.getValue(ids[i]).chunkSha256)) }

    fun chunkFrames(fileIndex: Int): List<Frame.Chunk> =
        ChunkPlanner.plan(files[fileIndex].sizeBytes, chunk.toLong()).map { Frame.Chunk(ids[fileIndex], it.index, contents[fileIndex].copyOfRange(it.offset.toInt(), it.offset.toInt() + it.length)) }
}

fun bytes(seed: Int, size: Int) = ByteArray(size) { (it * 131 + seed * 7 + (it ushr 8)).toByte() }
