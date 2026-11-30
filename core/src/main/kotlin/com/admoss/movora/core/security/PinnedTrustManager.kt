package com.admoss.movora.core.security

import java.net.Socket
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedTrustManager

/**
 * Trusts exactly one server public key and nothing else. Validity dates are deliberately not checked:
 * phones can have wrong clocks, and the key pin (delivered out of band in the QR code) is the trust anchor.
 * Extending [X509ExtendedTrustManager] keeps the JDK from layering host-name and algorithm checks on top.
 */
class PinnedTrustManager(pinnedSpkiSha256: ByteArray) : X509ExtendedTrustManager() {
    private val pin: ByteArray = pinnedSpkiSha256.copyOf()

    init {
        require(pin.size == 32) { "pinned fingerprint must be 32 bytes" }
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = verify(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = verify(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = verify(chain)

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = noClients()
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = noClients()
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = noClients()

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    private fun noClients(): Nothing = throw CertificateException("client certificates are not accepted")

    private fun verify(chain: Array<out X509Certificate>?) {
        if (chain == null || chain.isEmpty()) throw CertificateException("empty certificate chain")
        val actual = EphemeralCert.spkiSha256Of(chain[0])
        if (!MessageDigest.isEqual(actual, pin)) throw CertificateException("server key does not match the pinned fingerprint")
    }
}
