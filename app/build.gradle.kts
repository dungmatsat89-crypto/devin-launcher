plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.devin.launcher"
    compileSdk = 34

    // Khóa ký cố định: mọi bản build từ GitHub đều có cùng chữ ký, nên cài đè được lên bản cũ.
    signingConfigs {
        getByName("debug") {
            storeFile = file("devin-debug.keystore")
            storePassword = "android"
            keyAlias = "devin"
            keyPassword = "android"
        }
    }

    defaultConfig {
        applicationId = "com.devin.launcher"
        minSdk = 26
        targetSdk = 33
        versionCode = 30
        versionName = "30.0"
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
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
