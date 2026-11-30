package com.admoss.movora.core.security

import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate

/** A per-session identity: key pair plus self-signed certificate, kept in memory only. */
class EphemeralCert(val chain: Array<X509Certificate>, val privateKey: PrivateKey) {
    private val fingerprint: ByteArray = spkiSha256Of(chain[0])

    /** SHA-256 of the certificate's SubjectPublicKeyInfo; this is what the QR code carries and the receiver pins. */
    val spkiSha256: ByteArray get() = fingerprint.copyOf()

    companion object {
        fun spkiSha256Of(cert: X509Certificate): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(cert.publicKey.encoded)
    }
}

interface EphemeralCertProvider {
    fun create(): EphemeralCert
}
