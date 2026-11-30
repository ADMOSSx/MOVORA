package com.admoss.movora.core.security

import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.util.Date
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/**
 * Generates the per-session P-256 key and self-signed certificate.
 * Compiled and tested in CI only: the authoring sandbox cannot reach Maven Central for BouncyCastle.
 * No provider is named, so the platform's own crypto does the signing on Android and the JDK.
 */
class BouncyCastleCertProvider : EphemeralCertProvider {
    override fun create(): EphemeralCert {
        val keyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), SecureRandom()) }.generateKeyPair()
        val now = System.currentTimeMillis()
        val name = X500Name("CN=MOVORA")
        val builder = JcaX509v3CertificateBuilder(
            name, BigInteger(64, SecureRandom()), Date(now - DAY_MS), Date(now + 7 * DAY_MS), name, keyPair.public,
        )
        val signer = JcaContentSignerBuilder("SHA256withECDSA").build(keyPair.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
        return EphemeralCert(arrayOf(cert), keyPair.private)
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
