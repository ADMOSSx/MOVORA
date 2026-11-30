package com.admoss.movora.core.security

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class TokenGateTest {
    private val good = ByteArray(16) { (it + 1).toByte() }
    private val bad = ByteArray(16) { 9 }

    @Test fun correctTokenIsAcceptedOnce() {
        val gate = TokenGate(good)
        assertEquals(TokenResult.Accepted, gate.verify(good))
        assertEquals(TokenResult.Rejected, gate.verify(good))
    }

    @Test fun threeWrongTokensLockTheGateAndEvenTheCorrectTokenIsRefused() {
        val gate = TokenGate(good)
        assertEquals(TokenResult.Rejected, gate.verify(bad))
        assertEquals(TokenResult.Rejected, gate.verify(bad))
        assertEquals(TokenResult.LockedOut, gate.verify(bad))
        assertEquals(TokenResult.LockedOut, gate.verify(good))
    }

    @Test fun wrongLengthCountsAsAFailure() {
        val gate = TokenGate(good, maxFailures = 1)
        assertEquals(TokenResult.LockedOut, gate.verify(ByteArray(3)))
    }

    @Test fun twoWrongThenCorrectStillSucceeds() {
        val gate = TokenGate(good)
        gate.verify(bad); gate.verify(bad)
        assertEquals(TokenResult.Accepted, gate.verify(good))
    }

    @Test fun exactlyOneOfManyConcurrentCorrectAttemptsIsAccepted() {
        val gate = TokenGate(good, maxFailures = 1000)
        val accepted = AtomicInteger()
        val start = CountDownLatch(1)
        val threads = List(50) { thread { start.await(); if (gate.verify(good) == TokenResult.Accepted) accepted.incrementAndGet() } }
        start.countDown(); threads.forEach { it.join() }
        assertEquals(1, accepted.get())
    }

    @Test fun gateCopiesTheExpectedTokenSoLaterMutationCannotChangeIt() {
        val expected = good.copyOf()
        val gate = TokenGate(expected)
        expected.fill(0)
        assertEquals(TokenResult.Accepted, gate.verify(good))
    }
}
