package com.admoss.movora.core.security

import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class TlsHandshakeTest {
    private val a = TestCerts.load("certA")
    private val b = TestCerts.load("certB")
    private val old = TestCerts.load("certOld")

    /** Runs a one-byte echo server and a client; returns the negotiated protocol. */
    private fun connect(server: EphemeralCert, pin: ByteArray, clientProtocols: Array<String>? = null): String {
        val serverErrors = CopyOnWriteArrayList<Throwable>()
        val ss = TlsContexts.server(server).serverSocketFactory.createServerSocket(0, 1, InetAddress.getLoopbackAddress()) as SSLServerSocket
        val t = thread(isDaemon = true) {
            try {
                (ss.accept() as SSLSocket).use { s ->
                    s.soTimeout = 10_000
                    TlsContexts.harden(s)
                    s.startHandshake()
                    s.outputStream.write(s.inputStream.read())
                    s.outputStream.flush()
                }
            } catch (e: Throwable) { serverErrors += e }
        }
        try {
            val c = TlsContexts.client(pin).socketFactory.createSocket(InetAddress.getLoopbackAddress(), ss.localPort) as SSLSocket
            c.use {
                it.soTimeout = 10_000
                if (clientProtocols != null) it.enabledProtocols = clientProtocols else TlsContexts.harden(it)
                it.startHandshake()
                it.outputStream.write(42); it.outputStream.flush()
                assertEquals(42, it.inputStream.read())
                return it.session.protocol
            }
        } finally {
            ss.close(); t.join(5_000)
        }
    }

    @Test fun handshakeCompletesOverTls13WithPinnedKey() {
        assertEquals("TLSv1.3", connect(a, a.spkiSha256))
    }

    @Test fun handshakeSucceedsWithExpiredCertificateWhenPinMatches() {
        assertEquals("TLSv1.3", connect(old, old.spkiSha256))
    }

    @Test fun clientPinnedToWrongKeyFailsHandshake() {
        assertFailsWith<SSLException> { connect(a, b.spkiSha256) }
    }

    @Test fun clientRestrictedToTls12CannotConnect() {
        assertFailsWith<SSLException> { connect(a, a.spkiSha256, clientProtocols = arrayOf("TLSv1.2")) }
    }

    @Test fun hardenLeavesOnlyTls13Enabled() {
        val s = TlsContexts.client(a.spkiSha256).socketFactory.createSocket() as SSLSocket
        TlsContexts.harden(s)
        assertEquals(listOf("TLSv1.3"), s.enabledProtocols.toList())
        s.close()
    }
}
