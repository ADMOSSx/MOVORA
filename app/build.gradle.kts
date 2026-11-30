plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.admoss.movora"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "com.admoss.movora"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":library"))
    implementation(project(":player"))
    implementation(project(":sharing"))
}
