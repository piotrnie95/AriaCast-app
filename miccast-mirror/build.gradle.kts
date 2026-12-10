plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "pl.miccast.live"
    compileSdk = 36

    defaultConfig {
        applicationId = "pl.miccast.live"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1-experimental"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
}
