package com.admoss.movora.sharing

import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.SoftApConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.admoss.movora.core.platform.HotspotAdvice
import com.admoss.movora.core.platform.HotspotErrorMapper
import com.admoss.movora.core.platform.Role
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts the private, internet-less hotspot the receiver joins. Holds the system reservation until [stop], and reports
 * through [onStopped] if the system tears it down. Untested until run on a device (hotspot support varies by phone).
 */
class LocalOnlyHotspotProvider(private val context: Context) : LinkProvider {
    /** Called when the system stops the hotspot by itself (for example the user turned on tethering). */
    @Volatile var onStopped: (() -> Unit)? = null

    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    override suspend fun start(): LinkResult {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)) return LinkResult.NotReady(NotReadyReason.NO_WIFI_HARDWARE)
        if (!wifi.isWifiEnabled) return LinkResult.NotReady(NotReadyReason.WIFI_OFF)
        if (Permissions.blocking(context, Role.SENDER).isNotEmpty()) return LinkResult.NotReady(NotReadyReason.PERMISSION_MISSING)
        if (!Permissions.locationSwitchOk(context, Role.SENDER)) return LinkResult.NotReady(NotReadyReason.LOCATION_SWITCH_OFF)

        stop()
        val outcome = CompletableDeferred<LinkResult>()
        val callback = object : WifiManager.LocalOnlyHotspotCallback() {
            override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                reservation = res
                outcome.complete(describe(res))
            }

            override fun onStopped() {
                reservation = null
                onStopped?.invoke()
            }

            override fun onFailed(reason: Int) {
                outcome.complete(LinkResult.Failed(HotspotErrorMapper.map(reason), "The system could not start the hotspot (reason $reason)."))
            }
        }
        try {
            wifi.startLocalOnlyHotspot(callback, Handler(Looper.getMainLooper()))
        } catch (e: SecurityException) {
            return LinkResult.NotReady(NotReadyReason.PERMISSION_MISSING)
        } catch (e: IllegalStateException) {
            return LinkResult.Failed(HotspotAdvice.TURN_OFF_TETHERING, e.message ?: "The hotspot is already in use.")
        }
        return withTimeoutOrNull(START_TIMEOUT_MS) { outcome.await() }
            ?: LinkResult.Failed(HotspotAdvice.RETRY_THEN_DIAGNOSTICS, "The hotspot did not start within 15 seconds.")
    }

    override fun stop() {
        runCatching { reservation?.close() }
        reservation = null
    }

    @Suppress("DEPRECATION")
    private fun describe(res: WifiManager.LocalOnlyHotspotReservation): LinkResult {
        if (Build.VERSION.SDK_INT >= 30) {
            val c = res.softApConfiguration
            val ssid = (if (Build.VERSION.SDK_INT >= 33) c.wifiSsid?.toString() else c.ssid)?.trim('"') ?: ""
            val password = c.passphrase ?: ""
            val security = if (c.securityType == SoftApConfiguration.SECURITY_TYPE_WPA3_SAE) "WPA3" else "WPA2"
            val band = when (c.band) {
                SoftApConfiguration.BAND_2GHZ -> "2.4 GHz"
                SoftApConfiguration.BAND_5GHZ -> "5 GHz"
                SoftApConfiguration.BAND_6GHZ -> "6 GHz"
                else -> null
            }
            return LinkResult.Up(ssid, password, security, band)
        }
        val c = res.wifiConfiguration
        return LinkResult.Up(c?.SSID?.trim('"') ?: "", c?.preSharedKey?.trim('"') ?: "", "WPA2", null)
    }

    private companion object {
        const val START_TIMEOUT_MS = 15_000L
    }
}
