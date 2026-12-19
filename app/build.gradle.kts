plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.hisaab.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hisaab.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 58
        versionName = "1.13.9"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("hisaab.keystore")
            storePassword = "hisaab123"
            keyAlias = "hisaab"
            keyPassword = "hisaab123"
        }
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Encrypted SQLite
    implementation("net.zetetic:sqlcipher-android:4.6.1@aar")
    implementation("androidx.sqlite:sqlite:2.4.0")
    // Reads text out of PDF bank statements, fully on the phone
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
}
