package com.admoss.movora.core.platform

/** What the UI should advise after `LocalOnlyHotspot.Callback.onFailed(reason)` (spec 8.2). */
enum class HotspotAdvice { RETRY_THEN_TOGGLE_WIFI, RETRY_THEN_DIAGNOSTICS, TURN_OFF_TETHERING, POLICY_BLOCKED, UNKNOWN }

object HotspotErrorMapper {
    // WifiManager.LocalOnlyHotspotCallback reasons: 1 ERROR_NO_CHANNEL, 2 ERROR_GENERIC,
    // 3 ERROR_INCOMPATIBLE_MODE, 4 ERROR_TETHERING_DISALLOWED.
    fun map(reason: Int): HotspotAdvice = when (reason) {
        1 -> HotspotAdvice.RETRY_THEN_TOGGLE_WIFI
        2 -> HotspotAdvice.RETRY_THEN_DIAGNOSTICS
        3 -> HotspotAdvice.TURN_OFF_TETHERING
        4 -> HotspotAdvice.POLICY_BLOCKED
        else -> HotspotAdvice.UNKNOWN
    }
}
