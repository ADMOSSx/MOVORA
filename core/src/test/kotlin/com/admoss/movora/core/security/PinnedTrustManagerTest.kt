package com.admoss.movora.core.security

import java.security.cert.CertificateException
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import org.junit.jupiter.api.Test

class PinnedTrustManagerTest {
    private val a = TestCerts.load("certA")
    private val b = TestCerts.load("certB")
    private val old = TestCerts.load("certOld")

    @Test fun spkiFingerprintIs32BytesAndDiffersBetweenKeys() {
        assertEquals(32, a.spkiSha256.size)
        assertFalse(a.spkiSha256.contentEquals(b.spkiSha256))
    }

    @Test fun acceptsCertificateWhosePublicKeyIsPinned() {
        PinnedTrustManager(a.spkiSha256).checkServerTrusted(a.chain, "ECDSA")
    }

    @Test fun rejectsCertificateWithDifferentPublicKey() {
        assertFailsWith<CertificateException> { PinnedTrustManager(b.spkiSha256).checkServerTrusted(a.chain, "ECDSA") }
    }

    @Test fun acceptsCertificateOutsideItsValidityWindowWhenPinMatches() {
        // Phones can have wildly wrong clocks, and the key pin is the real trust anchor.
        PinnedTrustManager(old.spkiSha256).checkServerTrusted(old.chain, "ECDSA")
    }

    @Test fun stillRejectsExpiredCertificateWithWrongPin() {
        assertFailsWith<CertificateException> { PinnedTrustManager(a.spkiSha256).checkServerTrusted(old.chain, "ECDSA") }
    }

    @Test fun rejectsEmptyOrNullChain() {
        val tm = PinnedTrustManager(a.spkiSha256)
        assertFailsWith<CertificateException> { tm.checkServerTrusted(emptyArray(), "ECDSA") }
        assertFailsWith<CertificateException> { tm.checkServerTrusted(null, "ECDSA") }
    }

    @Test fun pinMustBeThirtyTwoBytes() {
        assertFailsWith<IllegalArgumentException> { PinnedTrustManager(ByteArray(31)) }
    }

    @Test fun clientCertificatesAreNeverTrustedByThePinningManager() {
        assertFailsWith<CertificateException> { PinnedTrustManager(a.spkiSha256).checkClientTrusted(a.chain, "ECDSA") }
    }

    @Test fun acceptedIssuersIsEmpty() {
        assertContentEquals(emptyArray<java.security.cert.X509Certificate>(), PinnedTrustManager(a.spkiSha256).acceptedIssuers)
    }
}
