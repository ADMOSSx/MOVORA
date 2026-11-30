package com.admoss.movora.core.security

import java.security.MessageDigest

sealed interface TokenResult {
    object Accepted : TokenResult
    object Rejected : TokenResult
    object LockedOut : TokenResult
}

/** Single-use, lock-out-after-N-failures check of the one-time token from the QR code. */
class TokenGate(expected: ByteArray, private val maxFailures: Int = 3) {
    private val expected: ByteArray = expected.copyOf()
    private var failures = 0
    private var used = false

    @Synchronized
    fun verify(candidate: ByteArray): TokenResult {
        if (failures >= maxFailures) return TokenResult.LockedOut
        if (!used && MessageDigest.isEqual(expected, candidate)) {
            used = true
            return TokenResult.Accepted
        }
        // A wrong guess or a replay of an already-used token both count against the gate.
        failures++
        return if (failures >= maxFailures) TokenResult.LockedOut else TokenResult.Rejected
    }
}
