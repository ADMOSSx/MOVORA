package com.admoss.movora.sharing

import com.admoss.movora.core.platform.Role
import com.admoss.movora.core.transfer.SessionState

enum class FileStatus { WAITING, VERIFIED, CHANGED, FAILED }

data class FileProgress(val fileId: String, val name: String, val sizeBytes: Long, val status: FileStatus)

/** Everything the Send, Receive and Transfer screens and the notification show. Only measured speeds are ever put here. */
data class TransferUiState(
    val active: Boolean = false,
    val role: Role? = null,
    val sessionId: String? = null,
    val state: SessionState = SessionState.PREPARING,
    val title: String = "",
    val totalBytes: Long = 0,
    val doneBytes: Long = 0,
    val bytesPerSecond: Double = 0.0,
    /** The band the hotspot reported (sender), when the platform says. */
    val band: String? = null,
    /** The text behind the QR code while the sender waits; also the manual pairing text. */
    val pairingText: String? = null,
    val notReady: NotReadyReason? = null,
    val message: String? = null,
    val files: List<FileProgress> = emptyList(),
)
