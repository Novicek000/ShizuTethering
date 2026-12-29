plugins {
    alias(libs.plugins.android.application)
}

// Tiles that only take up room in the panel, for ci/device_test.py. Never published.
android {
    namespace = "tiles"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.novicek000.shizutethering.testtiles"
        minSdk = 30
        targetSdk = 36
    }
}
