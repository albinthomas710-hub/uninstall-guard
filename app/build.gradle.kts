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
        versionCode = 6
        versionName = "1.5.0"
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

dependencies {
    // Test-only dependency — zero external libraries are packaged into the APK.
    testImplementation("junit:junit:4.13.2")
}
