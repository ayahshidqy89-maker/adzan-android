plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.arrumy.adzan"
    compileSdk = 36

    defaultConfig {
        applicationId = "id.arrumy.adzan"
        minSdk = 24
        targetSdk = 36
        versionCode = 13
        versionName = "1.5.6"
    }

    signingConfigs {
        // Kunci release Arrumy (PKCS12, alias "arrumy") — diisi workflow dari
        // GitHub Secrets (KEYSTORE_BASE64 → KEYSTORE_PATH, KEYSTORE_PASSWORD,
        // KEY_ALIAS, KEY_PASSWORD). Tanpa keystore, build release gagal.
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_PATH") ?: "arrumy-release.p12")
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS") ?: "arrumy"
            keyPassword = System.getenv("KEY_PASSWORD")
            // H3 (30 Nov 2026, banding NewPipe): APK v1.5.3/v1.5.4 TIDAK punya
            // tanda tangan JAR v1 — cuma v2. Layar installer Transsion tidak
            // mengenali APK tanpa v1 → menampilkan robot. Hidupkan v1 (dan
            // tegaskan v2) supaya APK v1.5.5 punya MANIFEST.MF + .SF + .RSA.
            // CATATAN: di Kotlin DSL namanya isV1SigningEnabled (bukan
            // v1SigningEnabled — itu bentuk Groovy; build #72 gagal
            // "Unresolved reference" karena nama itu).
            isV1SigningEnabled = true
            isV2SigningEnabled = true
        }
    }

    buildTypes {
        release {
            // Guard app-store-compliance (29 Nov 2026): R8 wajib aktif
            // sebelum Feb 2027 (isMinifyEnabled + isShrinkResources).
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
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
    // Lokasi perangkat (FusedLocationProviderClient) untuk waktu sholat berbasis GPS.
    // v1.1: play-services-location 21.3.0 (minSdk 19+, cocok AGP 8.5.2).
    implementation("com.google.android.gms:play-services-location:21.3.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")
}
