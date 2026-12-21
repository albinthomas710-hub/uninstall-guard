plugins {
    id("com.android.application")
}

android {
    namespace = "com.local.uninstallguard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.local.uninstallguard"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
        debug {
            applicationIdSuffix = ""
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Intentionally zero external dependencies: tiny, auditable, fully offline APK.
