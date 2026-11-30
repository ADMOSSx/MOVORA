plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.admoss.movora.library"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 29
    }
}

dependencies {
    implementation(project(":core"))
}
