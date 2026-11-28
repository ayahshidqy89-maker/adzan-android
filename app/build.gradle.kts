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
        versionCode = 3
        versionName = "1.1"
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

    // Ikon launcher dihasilkan dari berkas base64 (logo resmi Arrumy, dipakai
    // apa adanya — hanya di-crop ke isi + diskalakan, tidak digambar ulang).
    // PNG biner tidak bisa di-push lewat konektor GitHub (hanya teks UTF-8),
    // jadi PNG ikon disimpan sebagai teks base64 di app/icon-src/ dan di-decode
    // ke direktori resource hasil generate sebelum resource digabung.
    // Jalur ditulis sebagai string relatif (bukan Provider) supaya AGP
    // selalu memecahkannya ke app/build/... tanpa keanehan resolusi Provider.
    sourceSets {
        getByName("main") {
            res.srcDir("build/generated/res/launcher-icon")
        }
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

// ---------- Ikon launcher dari base64 ----------
// app/icon-src/ berisi 10 berkas teks base64 (5 densitas x 2 jenis):
//   ic_launcher_foreground_<densitas>.b64 — foreground adaptive icon (108dp, latar transparan)
//   ic_launcher_<densitas>.b64            — ikon legacy API < 26 (48dp, latar hijau tua)
// Tugas ini men-decode semuanya ke build/generated/res/launcher-icon/mipmap-*/.
// Berjalan sebelum preBuild DAN sebelum mergeDebugResources supaya resource
// sudah ada saat digabung. Jalur ditulis sebagai File polos (bukan Provider)
// supaya tidak ada keanehan resolusi di Gradle maupun AGP.
val iconSrcDirFile = File(projectDir, "icon-src")
val generatedIconDirFile = File(buildDir, "generated/res/launcher-icon")

val generateLauncherIcon = tasks.register("generateLauncherIcon") {
    inputs.dir(iconSrcDirFile)
    outputs.dir(generatedIconDirFile)
    doLast {
        val outRoot = generatedIconDirFile
        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        for (density in densities) {
            val dir = java.io.File(outRoot, "mipmap-$density").apply { mkdirs() }
            for (kind in listOf("ic_launcher_foreground", "ic_launcher")) {
                val b64File = java.io.File(iconSrcDirFile, "${kind}_$density.b64")
                // Base64 ditulis terbungkus 76 karakter per baris (format MIME).
                val bytes = java.util.Base64.getMimeDecoder().decode(b64File.readText())
                java.io.File(dir, "$kind.png").writeBytes(bytes)
            }
        }
    }
}

tasks.named("preBuild") {
    dependsOn(generateLauncherIcon)
}

// Sabuk + suspensi: pastikan merge resource (debug) menunggu ikon selesai
// digenerate, walau urutan preBuild berubah di AGP mendatang. Dibungkus
// afterEvaluate karena tugas varian (mergeDebugResources) baru didaftarkan
// AGP sesudah skrip ini dievaluasi — tasks.named langsung di sini bisa
// melempar UnknownTaskException.
afterEvaluate {
    tasks.named("mergeDebugResources") {
        dependsOn(generateLauncherIcon)
    }
}
