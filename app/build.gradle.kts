plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.gambit.chess"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.gambit.chess"
        minSdk = 21
        targetSdk = 34
        versionCode = 3
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("keystore/gambit-release.jks")
            storePassword = System.getenv("GAMBIT_KEYSTORE_PASSWORD") ?: "Gambit-Release-2026"
            keyAlias = System.getenv("GAMBIT_KEY_ALIAS") ?: "gambit"
            keyPassword = System.getenv("GAMBIT_KEY_PASSWORD") ?: "Gambit-Release-2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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

dependencies {
    testImplementation("junit:junit:4.13.2")
}
