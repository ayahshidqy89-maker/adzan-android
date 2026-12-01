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
 * OFFSET KALIBRASI — TETAP v1.5.7 (divalidasi 2 Des 2026, lihat
 * hidden_files/validasi-offset/ di repo kerja):
 * fajr +3, sunrise -3, dhuhr +2, asr +3, maghrib +3, isya +2 menit.
 * Cara validasi: persamaan Meeus (SINGAPORE 20/18, Syafi'i) ditulis ulang
 * di Python (hitung_sholat.py) dan dicocokkan dulu lawan nilai mentah
 * pustaka Adhan — cocok 9 dari 11 nilai menit pada 28 Nov + 2 Des 2026
 * (2 sisanya meleset 1 menit). Lalu dibandingkan lawan jadwal resmi
 * Bimas Islam Kemenag Banjarmasin (cermin MyQuran, id kota 2113) untuk
 * 365 hari 2026 (2 Des = 04:41/12:14/15:39/18:23/19:37; 31 Des =
 * 04:53/12:28/15:54/18:37/19:52 — cocok persis).
 * Offset dipilih yang meminimalkan GALAT MAKSIMUM lawan Kemenag, diuji
 * pada DUA konvensi pembulatan pustaka (bulat-ke-terdekat DAN potong-ke-
 * bawah — nilai menit pustaka yang sebenarnya tidak terlihat): offset
 * baru ini galat maksnya 1 menit pada kedua konvensi, untuk semua sholat,
 * sepanjang tahun. Offset lama (2/-4/3/2/4/2) galat maksnya 2 menit —
 * dan Subuh 2 Des tampil 04:40, 1 menit LEBIH AWAL dari Kemenag 04:41
 * (yang dilaporkan Imron; masjid Alalak bunyi 04:41/42). Dengan offset
 * baru, 2 Des: Subuh 04:41, Dzuhur 12:14, Ashar 15:40 (+1), Maghrib
 * 18:23, Isya 19:38 (+1) — tidak ada lagi yang lebih awal dari Kemenag
 * pada tanggal itu. Maghrib +3 (bukan +4): keduanya galat maks 1 menit;
 * +3 tepat pada 2 Des dan sebagian besar hari, +4 akan terlambat 1 menit
 * pada sebagian besar hari. Syuruq -3: lawan "terbit" Kemenag galat
 * maks 1 menit, rerata +0,19 (offset lama -4 rerata -0,81, hampir selalu
 * 1 menit lebih awal).
 * Bila suatu hari Kemenag mengubah jadwal, offset ini yang diubah —
 * JANGAN ubah metode atau mazhab.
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
        /** Syuruq (matahari terbit; sudah kena offset sunrise -3). */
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
            fajr = 3
            sunrise = -3
            dhuhr = 2
            asr = 3
            maghrib = 3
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
