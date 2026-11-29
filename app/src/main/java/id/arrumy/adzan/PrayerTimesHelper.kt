package id.arrumy.adzan

import android.content.Context
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerAdjustments
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date

/**
 * Hitung waktu sholat dengan pustaka Adhan v1 (batoulapps/adhan 1.2.1).
 *
 * Metode: SINGAPORE (sudut Fajr 20 / Isya 18), mazhab Syafi'i.
 *
 * v1.1 — LOKASI GPS: koordinat diambil dari lokasi yang tersimpan di Prefs
 * (dari GPS perangkat bila izin diberikan; bila tidak, cadangan Banjarmasin).
 * Zona waktu memakai zona sistem perangkat supaya waktu yang ditampilkan
 * adalah waktu lokal di tempat pengguna berada. Satu sumber hitung untuk
 * tampilan DAN alarm — jangan ada dua rumus.
 *
 * KENAPA v1 (Java), BUKAN adhan2 0.0.7: adhan2 butuh kotlin-stdlib 2.4.0 +
 * kotlinx-datetime 0.8.0 — metadata Kotlin 2.4 — sedangkan build ini terkunci
 * di AGP 8.5.2 + Gradle 8.7 (workflow) yang cuma mendukung Kotlin sampai 2.0.
 * adhan 1.2.1 murni Java (tanpa dependensi), matematikanya sama persis
 * (SINGAPORE 20/18, Syafi'i), dan cocok dengan stack PoC (Kotlin 1.9.24).
 *
 * OFFSET KALIBRASI — SEMENTARA (v1, dipertahankan v1.1 — JANGAN diubah):
 * fajr +2, sunrise -4, dhuhr +3, asr +2, maghrib +4, isya +2 menit.
 * Offset ini mencocokkan jadwal myquran Banjarmasin pada 28 Nov 2026,
 * TAPI satu tanggal tidak membuktikan offset itu berlaku sepanjang tahun.
 * WAJIB divalidasi lintas musim (12 tanggal, satu per bulan) lawan jadwal
 * resmi Bimas Islam Kemenag sebelum dijadikan tetap.
 */
object PrayerTimesHelper {
    /** Cadangan bila GPS tidak tersedia: Banjarmasin. */
    const val BANJARMASIN_LAT = -3.3196
    const val BANJARMASIN_LON = 114.5908

    /** Zona waktu perangkat (waktu lokal di tempat pengguna berada). */
    private fun zone(): ZoneId = ZoneId.systemDefault()

    /** Lima waktu adzan + hari-ke-dalam-tahun, untuk tanggal yang diminta. */
    data class DaySchedule(
        val date: LocalDate,
        val dayOfYear: Int,
        /** Urutan: Subuh, Dzuhur, Ashar, Maghrib, Isya. */
        val times: List<LocalDateTime>,
        /** Syuruq (matahari terbit; sudah kena offset sunrise -4). */
        val sunrise: LocalDateTime,
        /** Dhuha = Syuruq + 15 menit (matahari setinggi tombak, patokan Kemenag). */
        val dhuha: LocalDateTime,
    )

    /** Hitung jadwal untuk satu tanggal + satu lokasi. */
    fun scheduleFor(date: LocalDate, latitude: Double, longitude: Double): DaySchedule {
        // getParameters() = parameter bawaan SINGAPORE (Fajr 20, Isya 18).
        // CalculationParameters v1 adalah kelas Java dengan field publik —
        // tidak ada copy(); ubah field-nya langsung.
        val params = CalculationMethod.SINGAPORE.parameters
        params.madhab = Madhab.SHAFI
        params.adjustments = PrayerAdjustments().apply {
            fajr = 2
            sunrise = -4
            dhuhr = 3
            asr = 2
            maghrib = 4
            isha = 2
        }
        val zone = zone()
        val components = DateComponents(date.year, date.monthValue, date.dayOfMonth)
        val pt = PrayerTimes(Coordinates(latitude, longitude), components, params)
        fun toLocal(d: Date): LocalDateTime = d.toInstant().atZone(zone).toLocalDateTime()
        val sunrise = toLocal(pt.sunrise)
        return DaySchedule(
            date = date,
            dayOfYear = date.dayOfYear,
            times = listOf(toLocal(pt.fajr), toLocal(pt.dhuhr), toLocal(pt.asr), toLocal(pt.maghrib), toLocal(pt.isha)),
            sunrise = sunrise,
            // Dhuha = Syuruq + 15 menit. Terverifikasi lawan adhanpy
            // (29 Nov 2026, Banjarmasin): Syuruq 05:57 -> Dhuha 06:12.
            dhuha = sunrise.plusMinutes(15),
        )
    }

    /** Hitung jadwal memakai lokasi yang tersimpan (GPS / cadangan Banjarmasin). */
    fun scheduleFor(context: Context, date: LocalDate): DaySchedule {
        val loc = Prefs.getLocation(context)
        return scheduleFor(date, loc.latitude, loc.longitude)
    }

    fun today(context: Context): DaySchedule = scheduleFor(context, LocalDate.now(zone()))

    fun now(): LocalDateTime = LocalDateTime.now(zone())

    fun toEpochMillis(dt: LocalDateTime): Long = dt.atZone(zone()).toInstant().toEpochMilli()
}
