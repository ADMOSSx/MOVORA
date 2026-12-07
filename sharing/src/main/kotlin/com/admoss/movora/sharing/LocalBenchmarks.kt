package com.admoss.movora.sharing

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.system.Os
import com.admoss.movora.core.bench.BenchConfig
import com.admoss.movora.core.bench.BenchPhase
import com.admoss.movora.core.bench.BenchRun
import com.admoss.movora.core.security.BouncyCastleCertProvider
import com.admoss.movora.core.security.TlsContexts
import com.admoss.movora.core.storage.StorageMode
import com.admoss.movora.data.saf.ChannelSink
import com.admoss.movora.data.saf.ChannelSource
import com.admoss.movora.data.saf.FileFolder
import com.admoss.movora.data.saf.SafDocs
import com.admoss.movora.data.saf.SafFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Measurements that need only this phone, to find out which part of a transfer is the slow one: writing into the chosen
 * folder, reading from it, and TLS 1.3 encryption over loopback (a CPU ceiling, not Wi-Fi speed). Blocking work runs on IO.
 */
class LocalBenchmarks(private val context: Context) {
    private fun screenOn() = context.getSystemService(PowerManager::class.java).isInteractive
    private val stagingDir get() = File(context.filesDir, "bench-staging").also { it.mkdirs() }

    private fun benchDir(docs: SafDocs) = docs.ensureDirs("MOVORA", "Benchmarks")

    /** Writes [megabytes] MB (decimal) in chunk-sized pieces the way a transfer would, flushing every 8 chunks. */
    suspend fun diskWrite(treeUri: Uri, mode: StorageMode, megabytes: Int, chunkBytes: Long): BenchRun = withContext(Dispatchers.IO) {
        val docs = SafDocs(context, treeUri)
        val dir = benchDir(docs)
        docs.find(dir, TEST_NAME)?.let { docs.delete(it.docId) }
        val total = megabytes * 1_000_000L
        val buf = ByteArray(chunkBytes.toInt()).also { Random.nextBytes(it) }
        val started = System.nanoTime()
        if (mode == StorageMode.STAGED) {
            val local = File(stagingDir, TEST_NAME)
            ChannelSink.forFile(local, total).use { writeAll(it, total, buf) }
            check(SafFolder(docs, dir).copyFrom(FileFolder(stagingDir), TEST_NAME, TEST_NAME)) { "Copying into the library folder failed." }
            local.delete()
        } else {
            val docId = docs.createFile(dir, TEST_NAME) ?: error("The folder would not create a test file.")
            val pfd = docs.openFd(docId, "rw")
            runCatching { Os.ftruncate(pfd.fileDescriptor, total) }
            ChannelSink.forPfd(pfd).use { writeAll(it, total, buf) }
        }
        val millis = (System.nanoTime() - started) / 1_000_000
        BenchRun(BenchConfig(BenchPhase.RECEIVER_DISK_WRITE, 1, chunkBytes, "n/a", mode), "LOCAL", null, screenOn(), total, millis)
    }

    /** Reads back the file [diskWrite] made, then removes it. */
    suspend fun diskRead(treeUri: Uri, mode: StorageMode, chunkBytes: Long): BenchRun? = withContext(Dispatchers.IO) {
        val docs = SafDocs(context, treeUri)
        val dir = benchDir(docs)
        val entry = docs.find(dir, TEST_NAME) ?: return@withContext null
        val buf = ByteArray(chunkBytes.toInt())
        var read = 0L
        val started = System.nanoTime()
        ChannelSource.open(context, docs.docUri(entry.docId)).use { src ->
            val size = src.length()
            while (read < size) {
                val want = minOf(buf.size.toLong(), size - read).toInt()
                if (src.read(read, buf, want) != want) break
                read += want
            }
        }
        val millis = (System.nanoTime() - started) / 1_000_000
        docs.delete(entry.docId)
        BenchRun(BenchConfig(BenchPhase.SENDER_DISK_READ, 1, chunkBytes, "n/a", mode), "LOCAL", null, screenOn(), read, millis)
    }

    /** The TLS 1.3 suites this phone supports. */
    fun tlsSuites(): List<String> {
        val socket = TlsContexts.client(ByteArray(32)).socketFactory.createSocket() as SSLSocket
        return try {
            socket.supportedCipherSuites.filter { it in TLS13_SUITES }
        } finally {
            socket.close()
        }
    }

    /** Pushes [megabytes] MB through a loopback TLS 1.3 connection with one cipher suite and times it. */
    suspend fun tlsLoopback(megabytes: Int, suite: String, mode: StorageMode): BenchRun? = withContext(Dispatchers.IO) {
        val cert = BouncyCastleCertProvider().create()
        val server = TlsContexts.server(cert).serverSocketFactory.createServerSocket(0, 1, InetAddress.getLoopbackAddress()) as SSLServerSocket
        val total = megabytes * 1_000_000L
        val done = CountDownLatch(1)
        var received = 0L
        val worker = thread(isDaemon = true) {
            try {
                (server.accept() as SSLSocket).use { s ->
                    TlsContexts.harden(s)
                    s.enabledCipherSuites = arrayOf(suite)
                    s.startHandshake()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = s.inputStream.read(buf)
                        if (n < 0) break
                        received += n
                    }
                }
            } catch (e: Exception) {
                // reported through a short count below
            } finally {
                done.countDown()
            }
        }
        try {
            val client = TlsContexts.client(cert.spkiSha256).socketFactory.createSocket(InetAddress.getLoopbackAddress(), server.localPort) as SSLSocket
            client.use { c ->
                TlsContexts.harden(c)
                c.enabledCipherSuites = arrayOf(suite)
                c.startHandshake()
                val buf = ByteArray(64 * 1024).also { Random.nextBytes(it) }
                val started = System.nanoTime()
                var sent = 0L
                while (sent < total) {
                    val n = minOf(buf.size.toLong(), total - sent).toInt()
                    c.outputStream.write(buf, 0, n)
                    sent += n
                }
                c.outputStream.flush()
                c.close()
                done.await()
                val millis = (System.nanoTime() - started) / 1_000_000
                if (received < total) null
                else BenchRun(BenchConfig(BenchPhase.NETWORK_ONLY, 1, 1024L * 1024, suite, mode), "LOOPBACK", null, screenOn(), received, millis)
            }
        } finally {
            runCatching { server.close() }
            worker.join(2000)
        }
    }

    /** Creates (or replaces) the file used to measure a real phone-to-phone transfer; returns its Uri. */
    suspend fun createTestFile(treeUri: Uri, megabytes: Int): Uri = withContext(Dispatchers.IO) {
        val docs = SafDocs(context, treeUri)
        val dir = benchDir(docs)
        docs.find(dir, SHARE_NAME)?.let { docs.delete(it.docId) }
        val total = megabytes * 1_000_000L
        val docId = docs.createFile(dir, SHARE_NAME) ?: error("The folder would not create the test file.")
        val pfd = docs.openFd(docId, "rw")
        runCatching { Os.ftruncate(pfd.fileDescriptor, total) }
        ChannelSink.forPfd(pfd).use { writeAll(it, total, ByteArray(1024 * 1024).also { b -> Random.nextBytes(b) }) }
        docs.docUri(docId)
    }

    private fun writeAll(sink: ChannelSink, total: Long, buf: ByteArray) {
        var offset = 0L
        var sinceFlush = 0
        while (offset < total) {
            val n = minOf(buf.size.toLong(), total - offset).toInt()
            sink.write(offset, buf, n)
            offset += n
            if (++sinceFlush == FLUSH_EVERY) { sink.flush(); sinceFlush = 0 }
        }
        sink.flush()
    }

    private companion object {
        const val TEST_NAME = "bench-test.bin"
        const val SHARE_NAME = "movora-benchmark.bin"
        const val FLUSH_EVERY = 8
        val TLS13_SUITES = setOf("TLS_AES_128_GCM_SHA256", "TLS_AES_256_GCM_SHA384", "TLS_CHACHA20_POLY1305_SHA256")
    }
}
