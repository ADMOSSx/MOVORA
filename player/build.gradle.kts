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
