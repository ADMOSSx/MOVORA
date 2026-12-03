package com.admoss.movora.sharing

import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.transfer.SessionState
import com.admoss.movora.core.transfer.TransferStateMachine
import com.admoss.movora.data.MovoraDatabase
import com.admoss.movora.data.entities.TransferSessionEntity

/** Persists transfer sessions so a restart can mark unfinished ones INTERRUPTED instead of losing track of them. */
class TransferSessionStore(private val db: MovoraDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao get() = db.transferDao()

    suspend fun begin(sessionId: String, role: Role, title: String, totalBytes: Long) {
        dao.upsertSession(TransferSessionEntity(sessionId, role.name, SessionState.PREPARING.name, title, totalBytes, 0, clock()))
    }

    suspend fun update(sessionId: String, state: SessionState, doneBytes: Long) {
        dao.updateProgress(sessionId, state.name, doneBytes, clock())
    }

    /** Run once at app start: every active session becomes INTERRUPTED, because nothing is connected any more. */
    suspend fun recoverAfterRestart() {
        for (s in dao.activeSessions()) {
            val recovered = TransferStateMachine.recoverAfterRestart(SessionState.valueOf(s.state))
            dao.updateProgress(s.sessionId, recovered.name, s.doneBytes, clock())
        }
    }
}
