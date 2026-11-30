package com.admoss.movora.core.security

import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager

/** TLS 1.3 only. The sender presents an ephemeral certificate; the receiver pins its public key. */
object TlsContexts {
    private const val TLS13 = "TLSv1.3"

    fun server(cert: EphemeralCert): SSLContext {
        val password = UUID.randomUUID().toString().toCharArray()
        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("movora", cert.privateKey, password, cert.chain)
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keyStore, password) }
        return SSLContext.getInstance(TLS13).apply { init(kmf.keyManagers, null, SecureRandom()) }
    }

    fun client(pinnedSpkiSha256: ByteArray): SSLContext =
        SSLContext.getInstance(TLS13).apply { init(null, arrayOf<TrustManager>(PinnedTrustManager(pinnedSpkiSha256)), SecureRandom()) }

    fun harden(socket: SSLSocket) {
        socket.enabledProtocols = arrayOf(TLS13)
    }

    fun harden(server: SSLServerSocket) {
        server.enabledProtocols = arrayOf(TLS13)
    }
}
