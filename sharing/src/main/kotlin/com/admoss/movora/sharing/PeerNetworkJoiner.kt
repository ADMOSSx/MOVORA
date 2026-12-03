package com.admoss.movora.sharing

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import com.admoss.movora.core.wire.QrPayload
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket

sealed interface JoinResult {
    /** Joined; [host] is the sender's address on that network and [connect] opens sockets bound to it. */
    class Joined(val network: Network, val host: String) : JoinResult {
        fun connect(host: String, port: Int): Socket =
            network.socketFactory.createSocket().also { it.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS) }

        private companion object {
            const val CONNECT_TIMEOUT_MS = 5000
        }
    }

    /** The user refused the system prompt, or the network was not found in time. */
    object Unavailable : JoinResult
}

/**
 * Joins the sender's hotspot with a WifiNetworkSpecifier request. The NetworkCallback stays registered until [release],
 * because unregistering it drops the connection. Sockets are bound to the joined network instead of binding the whole
 * process, so the rest of the phone's traffic is untouched. Untested until run on a device.
 */
class PeerNetworkJoiner(context: Context) {
    /** Called when the joined network disappears (for example the sender stopped sharing). */
    @Volatile var onLost: (() -> Unit)? = null

    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null

    suspend fun join(p: QrPayload): JoinResult {
        release()
        val specifier = WifiNetworkSpecifier.Builder().setSsid(p.ssid).also {
            if (p.security == "WPA3") it.setWpa3Passphrase(p.password) else it.setWpa2Passphrase(p.password)
        }.build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()

        val network = CompletableDeferred<Network?>()
        var linkProps: LinkProperties? = null
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { network.complete(n) }
            override fun onUnavailable() { network.complete(null) }
            override fun onLinkPropertiesChanged(n: Network, lp: LinkProperties) { linkProps = lp }
            override fun onLost(n: Network) { onLost?.invoke() }
        }
        callback = cb
        cm.requestNetwork(request, cb, REQUEST_TIMEOUT_MS)

        val joined = withTimeoutOrNull(REQUEST_TIMEOUT_MS.toLong() + 2000) { network.await() }
        if (joined == null) {
            release()
            return JoinResult.Unavailable
        }
        // The gateway arrives with the link properties, a moment after the network itself.
        var host: String? = gateway(cm.getLinkProperties(joined) ?: linkProps)
        var waited = 0
        while (host == null && waited < GATEWAY_WAIT_MS) {
            delay(100)
            waited += 100
            host = gateway(cm.getLinkProperties(joined) ?: linkProps)
        }
        return JoinResult.Joined(joined, host ?: p.addressHint ?: DEFAULT_HOTSPOT_ADDRESS)
    }

    fun release() {
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        callback = null
    }

    private fun gateway(lp: LinkProperties?): String? {
        lp ?: return null
        lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress?.let { return it }
        if (Build.VERSION.SDK_INT >= 30) return (lp.dhcpServerAddress as? Inet4Address)?.hostAddress
        return null
    }

    private companion object {
        const val REQUEST_TIMEOUT_MS = 30_000
        const val GATEWAY_WAIT_MS = 5_000
        const val DEFAULT_HOTSPOT_ADDRESS = "192.168.43.1"
    }
}
