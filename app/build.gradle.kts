plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.arrumy.adzan"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.arrumy.adzan"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // java.time dipakai untuk hitung waktu sholat; minSdk 24 butuh desugaring.
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Pustaka hitung waktu sholat (batoulapps/adhan) — persamaan Meeus.
    // v1 1.2.1 (Java murni); adhan2 0.0.7 tidak dipakai karena butuh Kotlin 2.4
    // yang tidak didukung AGP 8.5.2 + Gradle 8.7 (workflow) — lihat PrayerTimesHelper.
    implementation("com.batoulapps.adhan:adhan:1.2.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")
}
