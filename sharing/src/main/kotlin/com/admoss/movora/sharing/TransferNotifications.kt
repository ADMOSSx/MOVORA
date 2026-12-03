package com.admoss.movora.sharing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.PowerManager
import android.net.wifi.WifiManager
import com.admoss.movora.core.transfer.SessionState
import com.admoss.movora.core.transfer.TransferMath

internal object TransferNotifications {
    const val CHANNEL_ID = "movora_transfer"
    const val NOTIFICATION_ID = 4101
    const val DONE_NOTIFICATION_ID = 4102
    const val FOREGROUND_TYPE = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "MOVORA sharing", NotificationManager.IMPORTANCE_LOW))
        }
    }

    fun progress(context: Context, s: TransferUiState): Notification {
        val remaining = s.totalBytes - s.doneBytes
        val text = when (s.state) {
            SessionState.WAITING -> "Waiting for the other phone…"
            SessionState.VERIFYING -> "Verifying files…"
            SessionState.INTERRUPTED -> "Connection lost — tap to resume"
            else -> "${TransferMath.speedText(s.bytesPerSecond)} · ${TransferMath.bytesText(s.doneBytes)} of ${TransferMath.bytesText(s.totalBytes)} · " +
                TransferMath.etaText(TransferMath.etaSeconds(remaining, s.bytesPerSecond))
        }
        val cancel = PendingIntent.getService(
            context, 1, Intent(context, TransferService::class.java).setAction(TransferService.ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val percent = (TransferMath.fraction(s.doneBytes, s.totalBytes) * 100).toInt()
        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (s.title.isEmpty()) "MOVORA" else s.title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, s.state == SessionState.WAITING || s.totalBytes == 0L)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel), "Cancel", cancel).build())
            .build()
    }

    fun finished(context: Context, s: TransferUiState) {
        val title = when (s.state) {
            SessionState.COMPLETE -> "Transfer complete"
            SessionState.INTERRUPTED -> "Transfer paused"
            SessionState.CANCELLED -> "Transfer cancelled"
            else -> "Transfer failed"
        }
        val n = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(s.message ?: s.title)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(DONE_NOTIFICATION_ID, n)
    }
}

/** CPU wake lock plus a best-effort Wi-Fi lock for the length of a transfer. */
internal class TransferLocks(context: Context) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var wake: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Synchronized
    fun acquire() {
        if (wake == null) wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "movora:transfer").apply { acquire(MAX_HOURS * 3_600_000L) }
        if (wifiLock == null) wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "movora:transfer").apply { acquire() }
    }

    @Synchronized
    fun release() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        wake = null
        wifiLock = null
    }

    private companion object {
        const val MAX_HOURS = 6
    }
}
