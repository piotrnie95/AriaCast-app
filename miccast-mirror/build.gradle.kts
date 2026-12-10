plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "pl.miccast.live"
    compileSdk = 36

    defaultConfig {
        applicationId = "pl.miccast.live.diag"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.2-diagnostic"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
}
