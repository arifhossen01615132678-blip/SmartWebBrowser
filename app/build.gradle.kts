plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.smart.webbrowser"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.smart.webbrowser"
        minSdk = 24
        targetSdk = 35
        versionCode = 5
        versionName = "5.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        create("fixedDebug") {
            storeFile = file("fixed-debug.keystore")
            storePassword = "android123"
            keyAlias = "smartbrowser"
            keyPassword = "android123"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("fixedDebug") }
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("fixedDebug") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
        implementation("io.github.anilbeesetti:nextlib-media3ext:1.7.1-0.9.0")
    implementation("io.github.anilbeesetti:nextlib-mediainfo:1.7.1-0.9.0")


}
