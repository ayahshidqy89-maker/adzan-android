package id.arrumy.adzan

import android.content.Context
import android.util.Base64
import java.io.File

/**
 * Daftar 12 suara muadzin + cara mengambil berkas MP3-nya.
 *
 * Suara disimpan sebagai teks base64 di res/raw (berkas .b64) karena jalur
 * push konektor GitHub hanya menerima teks UTF-8 — MP3 biner tidak bisa
 * di-push lewat sana. Saat pertama dipakai, tiap suara di-decode dan
 * disimpan ke filesDir, lalu MediaPlayer memutar berkas hasil decode itu.
 * Decode hanya sekali per suara (hasilnya di-cache).
 *
 * Rotasi: Subuh SELALU suara 12 (Mishary Fajr). Dzuhur/Ashar/Maghrib/Isya
 * memakai suara 1-11 dengan rumus (dayOfYear + prayerIndex) % 11,
 * prayerIndex: Dzuhur=0, Ashar=1, Maghrib=2, Isya=3.
 */
object VoiceStore {

    data class Voice(val number: Int, val display: String, val parts: List<Int>)

    val voices: List<Voice> = listOf(
        Voice(1, "Adzan Termerdu", listOf(R.raw.voice_01_termerdu_p00, R.raw.voice_01_termerdu_p01, R.raw.voice_01_termerdu_p02)),
        Voice(2, "Mishary Rashid Alafasy (Kurdi)", listOf(R.raw.voice_02_mishary_kurdi_p00, R.raw.voice_02_mishary_kurdi_p01, R.raw.voice_02_mishary_kurdi_p02)),
        Voice(3, "M. Alvin Fauzil Adzim", listOf(R.raw.voice_03_alvin_p00, R.raw.voice_03_alvin_p01, R.raw.voice_03_alvin_p02)),
        Voice(4, "Syekh Ziauddin (Aceh)", listOf(R.raw.voice_04_ziauddin_p00, R.raw.voice_04_ziauddin_p01, R.raw.voice_04_ziauddin_p02)),
        Voice(5, "Salim Bahanan", listOf(R.raw.voice_05_salim_p00, R.raw.voice_05_salim_p01)),
        Voice(6, "Daeng Syawal Mubarak", listOf(R.raw.voice_06_daeng_syawal_p00, R.raw.voice_06_daeng_syawal_p01, R.raw.voice_06_daeng_syawal_p02)),
        Voice(7, "Afrizal Bilal", listOf(R.raw.voice_07_afrizal_p00, R.raw.voice_07_afrizal_p01, R.raw.voice_07_afrizal_p02, R.raw.voice_07_afrizal_p03)),
        Voice(8, "Faiz Al-Atsary", listOf(R.raw.voice_08_faiz_p00, R.raw.voice_08_faiz_p01)),
        Voice(9, "Muhammad Taha Al-Junaid", listOf(R.raw.voice_09_taha_p00, R.raw.voice_09_taha_p01)),
        Voice(10, "Fahmi", listOf(R.raw.voice_10_fahmi_p00, R.raw.voice_10_fahmi_p01, R.raw.voice_10_fahmi_p02)),
        Voice(11, "Muzammil Hasballah", listOf(R.raw.voice_11_muzammil_p00, R.raw.voice_11_muzammil_p01)),
        Voice(12, "Mishary Rashid Alafasy (Fajr)", listOf(R.raw.voice_12_mishary_fajr_p00, R.raw.voice_12_mishary_fajr_p01, R.raw.voice_12_mishary_fajr_p02)),
    )

    /** Nomor suara (1-12) untuk satu sholat pada satu tanggal. prayerListIndex: 0=Subuh, 1=Dzuhur, 2=Ashar, 3=Maghrib, 4=Isya. */
    fun voiceNumberFor(prayerListIndex: Int, dayOfYear: Int): Int {
        if (prayerListIndex == 0) return 12 // Subuh selalu Mishary Fajr
        val rotationIndex = prayerListIndex - 1 // Dzuhur=0, Ashar=1, Maghrib=2, Isya=3
        return ((dayOfYear + rotationIndex) % 11) + 1 // suara 1..11
    }

    fun voiceByNumber(number: Int): Voice = voices.first { it.number == number }

    /**
     * Kembalikan berkas MP3 untuk suara ini. Decode base64 dari res/raw
     * hanya bila berkas cache belum ada; sesudahnya pakai cache.
     */
    fun resolveFile(context: Context, voice: Voice): File {
        val out = File(context.filesDir, "voice_%02d.mp3".format(voice.number))
        if (out.exists() && out.length() > 0) return out
        val sb = StringBuilder()
        for (resId in voice.parts) {
            context.resources.openRawResource(resId).use { stream ->
                sb.append(stream.bufferedReader().readText())
            }
        }
        val bytes = Base64.decode(sb.toString(), Base64.DEFAULT)
        out.outputStream().use { it.write(bytes) }
        return out
    }
}
