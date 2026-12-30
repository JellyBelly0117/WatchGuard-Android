
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.watchguard.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.watchguard.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.4"
    }

    signingConfigs {
        create("release") {
            storeFile = file("watchguard-release.jks")
            storePassword = System.getenv("WATCHGUARD_KEYSTORE_PASSWORD")
            keyAlias = "watchguard"
            keyPassword = System.getenv("WATCHGUARD_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
