plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.admoss.movora.player"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 29
    }
    lint {
        // Permissions are declared in the app manifest (checked by scripts/check_manifest.py in CI) and requested at runtime
        // through Permissions/PermissionPlanner, which per-module lint cannot see.
        disable += setOf("MissingPermission", "NotificationPermission")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":library"))
    api(libs.androidx.media3.exoplayer)
    api(libs.androidx.media3.ui)
}
