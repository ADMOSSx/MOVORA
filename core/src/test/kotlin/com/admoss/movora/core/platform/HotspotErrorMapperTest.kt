package com.admoss.movora.core.platform

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class HotspotErrorMapperTest {
    @Test fun noChannelMapsToRetryThenToggleWifi() = assertEquals(HotspotAdvice.RETRY_THEN_TOGGLE_WIFI, HotspotErrorMapper.map(1))

    @Test fun genericFailureMapsToRetryThenDiagnostics() = assertEquals(HotspotAdvice.RETRY_THEN_DIAGNOSTICS, HotspotErrorMapper.map(2))

    @Test fun incompatibleModeMapsToTurnOffTethering() = assertEquals(HotspotAdvice.TURN_OFF_TETHERING, HotspotErrorMapper.map(3))

    @Test fun tetheringDisallowedMapsToPolicyBlocked() = assertEquals(HotspotAdvice.POLICY_BLOCKED, HotspotErrorMapper.map(4))

    @Test fun unknownReasonsMapToUnknown() {
        for (r in listOf(0, 5, 99, -1, Int.MAX_VALUE)) assertEquals(HotspotAdvice.UNKNOWN, HotspotErrorMapper.map(r), "reason $r")
    }
}
