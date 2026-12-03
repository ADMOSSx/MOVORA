package com.admoss.movora.sharing

import android.app.Service
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The foreground service (type connectedDevice) that keeps a transfer alive. It is deliberately thin: the work is done by
 * [TransferCoordinator]. Not sticky, because a lost process also loses the peer connection; recovery is by resuming.
 * Untested until run on a device.
 */
class TransferService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var locks: TransferLocks
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        locks = TransferLocks(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val coordinator = (application as? TransferHost)?.coordinator
        if (coordinator == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_CANCEL) {
            coordinator.cancel()
            return START_NOT_STICKY
        }
        if (started) return START_NOT_STICKY
        started = true

        TransferNotifications.ensureChannel(this)
        startForeground(TransferNotifications.NOTIFICATION_ID, TransferNotifications.progress(this, coordinator.ui.value), TransferNotifications.FOREGROUND_TYPE)
        locks.acquire()
        val notifier = scope.launch {
            val nm = getSystemService(android.app.NotificationManager::class.java)
            while (isActive) {
                nm.notify(TransferNotifications.NOTIFICATION_ID, TransferNotifications.progress(this@TransferService, coordinator.ui.value))
                delay(NOTIFY_INTERVAL_MS)
            }
        }
        coordinator.run {
            notifier.cancel()
            TransferNotifications.finished(this, coordinator.ui.value)
            stopForeground(STOP_FOREGROUND_REMOVE)
            locks.release()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Android may cap long foreground services; progress is already saved, so just pause cleanly. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as? TransferHost)?.coordinator?.pause("Android paused the transfer after a long time. Open MOVORA to resume.")
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        locks.release()
        super.onDestroy()
    }

    companion object {
        const val ACTION_RUN = "com.admoss.movora.action.RUN_TRANSFER"
        const val ACTION_CANCEL = "com.admoss.movora.action.CANCEL_TRANSFER"
        private const val NOTIFY_INTERVAL_MS = 1000L
    }
}
