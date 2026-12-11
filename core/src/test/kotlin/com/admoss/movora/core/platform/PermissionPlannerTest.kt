package com.admoss.movora.core.platform

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class PermissionPlannerTest {
    private val coarse = "android.permission.ACCESS_COARSE_LOCATION"
    private val fine = "android.permission.ACCESS_FINE_LOCATION"
    private val nearby = "android.permission.NEARBY_WIFI_DEVICES"
    private val camera = "android.permission.CAMERA"
    private val notifications = "android.permission.POST_NOTIFICATIONS"

    private fun names(role: Role, sdk: Int) = PermissionPlanner.runtimeNeeded(role, sdk).map { it.permission }.toSet()

    @Test fun senderOnAndroid12NeedsFineAndCoarseLocationAndLocationServiceOn() {
        assertEquals(setOf(fine, coarse), names(Role.SENDER, 32))
        assertTrue(PermissionPlanner.needsLocationServiceOn(Role.SENDER, 32))
    }

    @Test fun senderOnAndroid13NeedsNearbyDevicesPlusOptionalNotificationsAndNoLocation() {
        assertEquals(setOf(nearby, notifications), names(Role.SENDER, 33))
        assertFalse(PermissionPlanner.needsLocationServiceOn(Role.SENDER, 33))
    }

    @Test fun senderOnOldestSupportedAndroid10NeedsFineLocation() {
        assertEquals(setOf(fine), names(Role.SENDER, 29))
        assertTrue(PermissionPlanner.needsLocationServiceOn(Role.SENDER, 29))
    }

    @Test fun receiverOnAndroid13NeedsNearbyDevicesAndCamera() {
        assertEquals(setOf(nearby, camera, notifications), names(Role.RECEIVER, 33))
    }

    @Test fun receiverOnAndroid12NeedsCameraOnly() {
        assertEquals(setOf(camera), names(Role.RECEIVER, 32))
        assertFalse(PermissionPlanner.needsLocationServiceOn(Role.RECEIVER, 32))
    }

    @Test fun senderNeverNeedsCameraBecauseItOnlyShowsTheQrCode() {
        for (sdk in listOf(29, 32, 33, 36)) assertFalse(camera in names(Role.SENDER, sdk), "sdk $sdk")
    }

    @Test fun postNotificationsIsOptionalAndOnlyFromAndroid13() {
        for (sdk in listOf(29, 31, 32)) assertFalse(notifications in names(Role.SENDER, sdk), "sdk $sdk")
        for (role in Role.values()) {
            val req = PermissionPlanner.runtimeNeeded(role, 33).single { it.permission == notifications }
            assertTrue(req.optional)
            assertTrue(req.runtime)
        }
    }

    @Test fun everyOtherRequirementIsMandatory() {
        for (role in Role.values()) for (sdk in listOf(29, 33, 36)) {
            assertTrue(PermissionPlanner.runtimeNeeded(role, sdk).filter { it.permission != notifications }.none { it.optional })
        }
    }

    @Test fun newerAndroidVersionsBehaveLikeAndroid13() {
        for (sdk in listOf(34, 35, 36, 37)) {
            assertEquals(names(Role.SENDER, 33), names(Role.SENDER, sdk), "sender sdk $sdk")
            assertEquals(names(Role.RECEIVER, 33), names(Role.RECEIVER, sdk), "receiver sdk $sdk")
        }
    }

    @Test fun noDuplicatePermissionsInAPlan() {
        for (role in Role.values()) for (sdk in listOf(29, 33, 36)) {
            val list = PermissionPlanner.runtimeNeeded(role, sdk).map { it.permission }
            assertEquals(list.toSet().size, list.size)
        }
    }
}
