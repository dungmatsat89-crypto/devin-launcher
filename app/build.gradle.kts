plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.devin.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.devin.launcher"
        minSdk = 26
        targetSdk = 33
        versionCode = 16
        versionName = "16.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
