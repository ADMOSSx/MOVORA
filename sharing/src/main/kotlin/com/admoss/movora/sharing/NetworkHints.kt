package com.admoss.movora.sharing

import java.net.Inet4Address
import java.net.NetworkInterface

/** A best-guess address of the hotspot interface, used only as a fallback hint inside the QR code. */
object NetworkHints {
    private val hotspotInterfaces = listOf("ap0", "swlan0", "wlan1", "wlan2")

    fun hotspotAddressHint(): String? = runCatching {
        val all = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        hotspotInterfaces.firstNotNullOfOrNull { name ->
            all.firstOrNull { it.name == name }?.inetAddresses?.toList()?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }?.hostAddress
        }
    }.getOrNull()
}
