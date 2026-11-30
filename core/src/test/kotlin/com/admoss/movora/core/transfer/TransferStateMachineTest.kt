package com.admoss.movora.core.transfer

import com.admoss.movora.core.transfer.SessionState.*
import com.admoss.movora.core.transfer.TransferEvent.*
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class TransferStateMachineTest {
    private fun machine(vararg events: TransferEvent, from: SessionState = PREPARING) =
        TransferStateMachine(from).also { m -> events.forEach { m.apply(it) } }

    @Test fun senderHappyPath() {
        val m = TransferStateMachine()
        assertEquals(WAITING, m.apply(HotspotReady))
        assertEquals(CONNECTED, m.apply(PeerConnected))
        assertEquals(TRANSFERRING, m.apply(BytesFlowing))
        assertEquals(VERIFYING, m.apply(AllBytesReceived))
        assertEquals(COMPLETE, m.apply(AllVerified))
    }

    @Test fun receiverCanConnectStraightFromPreparing() {
        assertEquals(CONNECTED, machine(PeerConnected).state)
    }

    @Test fun nothingToSendGoesFromConnectedToVerifying() {
        assertEquals(VERIFYING, machine(PeerConnected, AllBytesReceived).state)
    }

    @Test fun linkLostWhileTransferringIsInterruptedNotFailed() {
        assertEquals(INTERRUPTED, machine(HotspotReady, PeerConnected, BytesFlowing, LinkLost).state)
    }

    @Test fun linkLostIsIgnoredOnceEverythingIsReceived() {
        assertEquals(VERIFYING, machine(PeerConnected, BytesFlowing, AllBytesReceived, LinkLost).state)
    }

    @Test fun pauseAndResumeReturnToTransferring() {
        val m = machine(PeerConnected, BytesFlowing, UserPause)
        assertEquals(PAUSED, m.state)
        assertEquals(TRANSFERRING, m.apply(UserResume))
    }

    @Test fun lateBytesWhilePausedDoNotChangeState() {
        assertEquals(PAUSED, machine(PeerConnected, BytesFlowing, UserPause, BytesFlowing).state)
    }

    @Test fun linkLostWhilePausedIsInterrupted() {
        assertEquals(INTERRUPTED, machine(PeerConnected, BytesFlowing, UserPause, LinkLost).state)
    }

    @Test fun interruptedSessionCanResumeThroughPreparingAndReconnect() {
        val m = machine(PeerConnected, BytesFlowing, LinkLost)
        assertEquals(PREPARING, m.apply(UserResume))
        assertEquals(WAITING, m.apply(HotspotReady))
        assertEquals(CONNECTED, m.apply(PeerConnected))
    }

    @Test fun interruptedReceiverCanReconnectDirectly() {
        assertEquals(CONNECTED, machine(PeerConnected, BytesFlowing, LinkLost, PeerConnected).state)
    }

    @Test fun cancelFromAnyNonTerminalStateIsCancelled() {
        for (s in SessionState.values().filter { it !in setOf(COMPLETE, FAILED, CANCELLED) }) {
            assertEquals(CANCELLED, TransferStateMachine(s).apply(UserCancel), "from $s")
        }
    }

    @Test fun failureFromAnyNonTerminalStateIsFailedAndRemembersTheReason() {
        val m = machine(PeerConnected, BytesFlowing, Failure("disk full"))
        assertEquals(FAILED, m.state)
        assertEquals("disk full", m.failureReason)
        assertNull(machine(PeerConnected).failureReason)
    }

    @Test fun terminalStatesIgnoreEveryEvent() {
        val events = listOf(HotspotReady, PeerConnected, BytesFlowing, UserPause, UserResume, LinkLost, AllBytesReceived, AllVerified, Failure("x"), UserCancel)
        for (terminal in listOf(COMPLETE, FAILED, CANCELLED)) {
            val m = TransferStateMachine(terminal)
            events.forEach { assertEquals(terminal, m.apply(it), "$terminal after $it") }
        }
    }

    @Test fun recoverAfterRestartTurnsActiveStatesIntoInterrupted() {
        for (s in listOf(PREPARING, WAITING, CONNECTED, TRANSFERRING, PAUSED, VERIFYING, INTERRUPTED)) {
            assertEquals(INTERRUPTED, TransferStateMachine.recoverAfterRestart(s), "from $s")
        }
    }

    @Test fun recoverAfterRestartKeepsTerminalStates() {
        for (s in listOf(COMPLETE, FAILED, CANCELLED)) assertEquals(s, TransferStateMachine.recoverAfterRestart(s))
    }
}
