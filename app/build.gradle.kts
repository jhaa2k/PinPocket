plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.jhaa2k.pinpocket"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.jhaa2k.pinpocket"
        minSdk = 29
        targetSdk = 35
        versionCode = 11
        versionName = "0.4.5"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}
kotlin {
    jvmToolchain(17)
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
