package id.arrumy.adzan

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
 * Hitung waktu sholat Banjarmasin dengan pustaka Adhan v1 (batoulapps/adhan 1.2.1).
 *
 * Metode: SINGAPORE (sudut Fajr 20 / Isya 18), mazhab Syafi'i.
 *
 * KENAPA v1 (Java), BUKAN adhan2 0.0.7: adhan2 butuh kotlin-stdlib 2.4.0 +
 * kotlinx-datetime 0.8.0 — metadata Kotlin 2.4 — sedangkan build ini terkunci
 * di AGP 8.5.2 + Gradle 8.7 (workflow) yang cuma mendukung Kotlin sampai 2.0.
 * adhan 1.2.1 murni Java (tanpa dependensi), matematikanya sama persis
 * (SINGAPORE 20/18, Syafi'i), dan cocok dengan stack PoC (Kotlin 1.9.24).
 *
 * OFFSET KALIBRASI — SEMENTARA (v1): fajr +2, sunrise -4, dhuhr +3, asr +2,
 * maghrib +4, isya +2 menit. Offset ini mencocokkan jadwal myquran Banjarmasin
 * pada 28 Nov 2026, TAPI satu tanggal tidak membuktikan offset itu berlaku
 * sepanjang tahun. WAJIB divalidasi lintas musim (12 tanggal, satu per bulan)
 * lawan jadwal resmi Bimas Islam Kemenag sebelum dijadikan tetap.
 * Satu sumber hitung untuk tampilan DAN alarm — jangan ada dua rumus.
 */
object PrayerTimesHelper {
    private val ZONE: ZoneId = ZoneId.of("Asia/Makassar")
    private val COORDS = Coordinates(-3.3196, 114.5908) // Banjarmasin

    /** Lima waktu adzan + hari-ke-dalam-tahun, untuk tanggal yang diminta. */
    data class DaySchedule(
        val date: LocalDate,
        val dayOfYear: Int,
        /** Urutan: Subuh, Dzuhur, Ashar, Maghrib, Isya. */
        val times: List<LocalDateTime>,
    )

    fun scheduleFor(date: LocalDate): DaySchedule {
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
        val components = DateComponents(date.year, date.monthValue, date.dayOfMonth)
        val pt = PrayerTimes(COORDS, components, params)
        fun toLocal(d: Date): LocalDateTime = d.toInstant().atZone(ZONE).toLocalDateTime()
        return DaySchedule(
            date = date,
            dayOfYear = date.dayOfYear,
            times = listOf(toLocal(pt.fajr), toLocal(pt.dhuhr), toLocal(pt.asr), toLocal(pt.maghrib), toLocal(pt.isha)),
        )
    }

    fun today(): DaySchedule = scheduleFor(LocalDate.now(ZONE))

    fun now(): LocalDateTime = LocalDateTime.now(ZONE)

    fun toEpochMillis(dt: LocalDateTime): Long = dt.atZone(ZONE).toInstant().toEpochMilli()
}
