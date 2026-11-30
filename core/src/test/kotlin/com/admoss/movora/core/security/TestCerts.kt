package com.admoss.movora.core.security

import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate

/** Loads the keytool-generated fixtures from scripts/make-fixtures.sh. */
object TestCerts {
    fun load(name: String): EphemeralCert {
        val stream = TestCerts::class.java.getResourceAsStream("/$name.p12") ?: error("fixture $name.p12 not found")
        val ks = KeyStore.getInstance("PKCS12").apply { stream.use { load(it, "testtest".toCharArray()) } }
        val key = ks.getKey("mv", "testtest".toCharArray()) as PrivateKey
        val chain = ks.getCertificateChain("mv").map { it as X509Certificate }.toTypedArray()
        return EphemeralCert(chain, key)
    }
}
