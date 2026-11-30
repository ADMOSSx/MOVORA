package com.admoss.movora.core.security

import java.net.InetAddress
import java.security.interfaces.ECPublicKey
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.jupiter.api.Test

/** CI-only (needs BouncyCastle from Maven Central). The sandbox harness skips files named *BouncyCastle*. */
class BouncyCastleCertProviderTest {
    private val provider = BouncyCastleCertProvider()

    @Test fun createsP256CertificateWith32ByteFingerprint() {
        val cert = provider.create()
        val key = cert.chain[0].publicKey as ECPublicKey
        assertEquals(256, key.params.curve.field.fieldSize)
        assertEquals(32, cert.spkiSha256.size)
    }

    @Test fun eachCallProducesADifferentIdentity() {
        assertFalse(provider.create().spkiSha256.contentEquals(provider.create().spkiSha256))
    }

    @Test fun generatedCertificateCompletesAPinnedTls13Handshake() {
        val cert = provider.create()
        val ss = TlsContexts.server(cert).serverSocketFactory.createServerSocket(0, 1, InetAddress.getLoopbackAddress()) as SSLServerSocket
        val t = thread(isDaemon = true) {
            (ss.accept() as SSLSocket).use { s -> TlsContexts.harden(s); s.startHandshake(); s.outputStream.write(s.inputStream.read()) }
        }
        val c = TlsContexts.client(cert.spkiSha256).socketFactory.createSocket(InetAddress.getLoopbackAddress(), ss.localPort) as SSLSocket
        c.use { TlsContexts.harden(it); it.startHandshake(); it.outputStream.write(7); assertEquals(7, it.inputStream.read()); assertEquals("TLSv1.3", it.session.protocol) }
        ss.close(); t.join(5_000)
    }
}
