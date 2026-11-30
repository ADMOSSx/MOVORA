package com.admoss.movora.core.transfer

enum class SessionState { PREPARING, WAITING, CONNECTED, TRANSFERRING, PAUSED, INTERRUPTED, VERIFYING, COMPLETE, FAILED, CANCELLED;
    val isTerminal: Boolean get() = this == COMPLETE || this == FAILED || this == CANCELLED
}

sealed interface TransferEvent {
    object HotspotReady : TransferEvent
    object PeerConnected : TransferEvent
    object BytesFlowing : TransferEvent
    object UserPause : TransferEvent
    object UserResume : TransferEvent
    object LinkLost : TransferEvent
    object AllBytesReceived : TransferEvent
    object AllVerified : TransferEvent
    data class Failure(val reason: String) : TransferEvent
    object UserCancel : TransferEvent
}

/** Legal transitions of spec section 8.6. A lost link is INTERRUPTED (resumable), never FAILED. */
class TransferStateMachine(initial: SessionState = SessionState.PREPARING) {
    var state: SessionState = initial
        private set
    var failureReason: String? = null
        private set

    @Synchronized
    fun apply(event: TransferEvent): SessionState {
        if (state.isTerminal) return state
        when (event) {
            TransferEvent.UserCancel -> state = SessionState.CANCELLED
            is TransferEvent.Failure -> { failureReason = event.reason; state = SessionState.FAILED }
            else -> next(state, event)?.let { state = it }
        }
        return state
    }

    private fun next(s: SessionState, e: TransferEvent): SessionState? = when (e) {
        TransferEvent.HotspotReady -> if (s == SessionState.PREPARING) SessionState.WAITING else null
        TransferEvent.PeerConnected ->
            if (s == SessionState.PREPARING || s == SessionState.WAITING || s == SessionState.INTERRUPTED) SessionState.CONNECTED else null
        TransferEvent.BytesFlowing -> if (s == SessionState.CONNECTED) SessionState.TRANSFERRING else null
        TransferEvent.UserPause -> if (s == SessionState.TRANSFERRING) SessionState.PAUSED else null
        TransferEvent.UserResume -> when (s) {
            SessionState.PAUSED -> SessionState.TRANSFERRING
            SessionState.INTERRUPTED -> SessionState.PREPARING
            else -> null
        }
        TransferEvent.LinkLost ->
            if (s == SessionState.WAITING || s == SessionState.CONNECTED || s == SessionState.TRANSFERRING || s == SessionState.PAUSED) SessionState.INTERRUPTED else null
        TransferEvent.AllBytesReceived -> if (s == SessionState.CONNECTED || s == SessionState.TRANSFERRING) SessionState.VERIFYING else null
        TransferEvent.AllVerified -> if (s == SessionState.VERIFYING) SessionState.COMPLETE else null
        TransferEvent.UserCancel, is TransferEvent.Failure -> null
    }

    companion object {
        /** After a process restart nothing is connected any more: every active session becomes INTERRUPTED. */
        fun recoverAfterRestart(persisted: SessionState): SessionState =
            if (persisted.isTerminal) persisted else SessionState.INTERRUPTED
    }
}
