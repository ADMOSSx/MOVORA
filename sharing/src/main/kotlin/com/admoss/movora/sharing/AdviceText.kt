package com.admoss.movora.sharing

import com.admoss.movora.core.platform.HotspotAdvice

/** Plain-language guidance for each way starting the hotspot can fail. */
object AdviceText {
    fun forAdvice(advice: HotspotAdvice, detail: String): String = when (advice) {
        HotspotAdvice.RETRY_THEN_TOGGLE_WIFI -> "No free Wi-Fi channel. Try again; if it keeps failing, turn Wi-Fi off and on first."
        HotspotAdvice.RETRY_THEN_DIAGNOSTICS -> "The hotspot could not start. Try again; if it keeps failing, run Sharing diagnostics in Settings."
        HotspotAdvice.TURN_OFF_TETHERING -> "Turn off Personal hotspot / tethering, then try again."
        HotspotAdvice.POLICY_BLOCKED -> "This phone, its carrier or a work profile blocks local hotspots, so sharing cannot run here."
        HotspotAdvice.UNKNOWN -> detail
    }

    fun forNotReady(reason: NotReadyReason): String = when (reason) {
        NotReadyReason.NO_WIFI_HARDWARE -> "This device has no Wi-Fi, so it cannot share directly."
        NotReadyReason.WIFI_OFF -> "Turn Wi-Fi on, then try again."
        NotReadyReason.PERMISSION_MISSING -> "MOVORA needs the nearby-devices permission to start sharing."
        NotReadyReason.LOCATION_SWITCH_OFF -> "Turn on Location in your phone's quick settings (Android 12 and older need it to start a hotspot)."
    }
}
