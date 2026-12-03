package com.admoss.movora.sharing

import com.admoss.movora.core.platform.HotspotAdvice

enum class NotReadyReason { NO_WIFI_HARDWARE, WIFI_OFF, PERMISSION_MISSING, LOCATION_SWITCH_OFF }

sealed interface LinkResult {
    /** The hotspot is up; [band] is only known when the platform reports a single band. */
    data class Up(val ssid: String, val password: String, val security: String, val band: String?) : LinkResult

    /** A precondition failed before trying; the UI says exactly what to fix. */
    data class NotReady(val reason: NotReadyReason) : LinkResult

    /** The platform refused or failed to start the hotspot. */
    data class Failed(val advice: HotspotAdvice, val detail: String) : LinkResult
}

/**
 * Creates the direct link the sender listens on. The MVP has exactly one implementation (LocalOnlyHotspotProvider);
 * the interface stays so a Wi-Fi Direct provider can be added later without touching the rest.
 */
interface LinkProvider {
    suspend fun start(): LinkResult

    /** Closes the link. Safe to call more than once. */
    fun stop()
}
