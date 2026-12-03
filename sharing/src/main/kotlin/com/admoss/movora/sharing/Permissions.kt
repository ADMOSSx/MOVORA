package com.admoss.movora.sharing

import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import com.admoss.movora.core.platform.PermissionPlanner
import com.admoss.movora.core.platform.PermissionRequirement
import com.admoss.movora.core.platform.Role

/** What still has to be granted before a role can start sharing. The plan itself comes from core's PermissionPlanner. */
object Permissions {
    /** Runtime permissions this role needs on this device that are not granted yet. */
    fun missing(context: Context, role: Role): List<PermissionRequirement> =
        PermissionPlanner.runtimeNeeded(role, Build.VERSION.SDK_INT)
            .filter { context.checkSelfPermission(it.permission) != PackageManager.PERMISSION_GRANTED }

    /** The mandatory subset of [missing]: the ones that block sharing. */
    fun blocking(context: Context, role: Role): List<PermissionRequirement> = missing(context, role).filter { !it.optional }

    /** Android 12 and below also need the system Location switch on to start a local-only hotspot. */
    fun locationSwitchOk(context: Context, role: Role): Boolean {
        if (!PermissionPlanner.needsLocationServiceOn(role, Build.VERSION.SDK_INT)) return true
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isLocationEnabled
    }
}
