package com.admoss.movora.core.platform

enum class Role { SENDER, RECEIVER }

/** [optional] permissions improve the experience but must never block a transfer (notifications). */
data class PermissionRequirement(val permission: String, val runtime: Boolean, val optional: Boolean = false)

/** Which runtime permissions each role needs on a given Android version (spec 8.2a). Manifest-only permissions are not listed. */
object PermissionPlanner {
    private const val COARSE_LOCATION = "android.permission.ACCESS_COARSE_LOCATION"
    private const val FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"
    private const val NEARBY_WIFI_DEVICES = "android.permission.NEARBY_WIFI_DEVICES"
    private const val CAMERA = "android.permission.CAMERA"
    private const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
    private const val ANDROID_12 = 31
    private const val ANDROID_13 = 33

    fun runtimeNeeded(role: Role, sdkInt: Int): List<PermissionRequirement> {
        val out = mutableListOf<PermissionRequirement>()
        when (role) {
            Role.SENDER -> {
                // Android 12 ignores a fine-location request that does not ask for coarse location too.
                if (sdkInt in ANDROID_12 until ANDROID_13) out += PermissionRequirement(COARSE_LOCATION, runtime = true)
                out += PermissionRequirement(if (sdkInt >= ANDROID_13) NEARBY_WIFI_DEVICES else FINE_LOCATION, runtime = true)
            }
            Role.RECEIVER -> {
                if (sdkInt >= ANDROID_13) out += PermissionRequirement(NEARBY_WIFI_DEVICES, runtime = true)
                out += PermissionRequirement(CAMERA, runtime = true)
            }
        }
        if (sdkInt >= ANDROID_13) out += PermissionRequirement(POST_NOTIFICATIONS, runtime = true, optional = true)
        return out
    }

    /** Starting a local-only hotspot on Android 12 and below also needs the system Location switch turned on. */
    fun needsLocationServiceOn(role: Role, sdkInt: Int): Boolean = role == Role.SENDER && sdkInt < ANDROID_13
}
