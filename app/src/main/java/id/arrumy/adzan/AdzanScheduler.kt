package id.arrumy.adzan

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Penjadwalan alarm adzan. Alarm WAJIB bunyi walau aplikasi ditutup / di-swipe
 * dari recent apps, jadi dipakai AlarmManager (bukan WorkManager / Handler).
 *
 * Alur: MainActivity / BootReceiver / AdzanService memanggil scheduleAll().
 * scheduleAll() memasang alarm untuk tiap sholat yang masih akan datang hari
 * ini (dan Subuh besok bila kelimanya sudah lewat). Sesudah satu adzan bunyi,
 * AdzanService memanggil scheduleAll() lagi untuk sholat berikutnya.
 *
 * v1.1: waktu dihitung dari lokasi yang tersimpan (GPS / cadangan Banjarmasin)
 * lewat PrayerTimesHelper — bila lokasi berubah, panggil scheduleAll() lagi
 * supaya alarm dijadwal ulang dengan waktu yang baru.
 *
 * v1.5.7 — setAlarmClock JADI UTAMA (dulu setExactAndAllowWhileIdle):
 * setAlarmClock tidak butuh izin alarm-tepat, paling andal menembus Doze
 * dan pembunuh-aplikasi-latar OEM (Transsion/HiOS), dan saat alarmnya
 * berbunyi sistem memberi aplikasi izin sementara untuk menyalakan
 * foreground service dari latar. setExactAndAllowWhileIdle tinggal
 * cadangan bila setAlarmClock melempar pengecualian. AlarmClockInfo
 * memakai intent pembuka MainActivity supaya ikon alarm di bilah status
 * bila diketuk membuka aplikasi (bukan memicu adzan).
 */
object AdzanScheduler {
    const val ACTION_ADZAN = "id.arrumy.adzan.ACTION_ADZAN"
    const val EXTRA_PRAYER_INDEX = "prayer_index"
    const val EXTRA_DATE = "date"

    val PRAYER_NAMES = listOf("Subuh", "Dzuhur", "Ashar", "Maghrib", "Isya")

    /** Sholat berikutnya yang aktif (hari ini, atau Subuh besok bila sudah lewat semua). */
    data class NextPrayer(val index: Int, val time: LocalDateTime, val dayOfYear: Int)

    fun nextPrayer(context: Context): NextPrayer? {
        val now = PrayerTimesHelper.now()
        val today = PrayerTimesHelper.today(context)
        for (i in 0..4) {
            if (!Prefs.isEnabled(context, i)) continue
            if (today.times[i].isAfter(now)) {
                return NextPrayer(i, today.times[i], today.dayOfYear)
            }
        }
        // Semua sudah lewat hari ini — Subuh besok (bila aktif).
        if (Prefs.isEnabled(context, 0)) {
            val t = PrayerTimesHelper.scheduleFor(context, today.date.plusDays(1))
            return NextPrayer(0, t.times[0], t.dayOfYear)
        }
        return null
    }

    /** Pasang alarm untuk semua sholat aktif yang masih akan datang. */
    fun scheduleAll(context: Context) {
        val now = PrayerTimesHelper.now()
        val today = PrayerTimesHelper.today(context)
        var anyScheduled = false
        for (i in 0..4) {
            if (!Prefs.isEnabled(context, i)) {
                cancel(context, i)
                continue
            }
            if (today.times[i].isAfter(now)) {
                setAlarm(context, i, today.date, today.times[i])
                anyScheduled = true
            }
        }
        if (!anyScheduled && Prefs.isEnabled(context, 0)) {
            // Kelimanya sudah lewat — jadwalkan Subuh besok.
            val tomorrow = PrayerTimesHelper.scheduleFor(context, today.date.plusDays(1))
            setAlarm(context, 0, tomorrow.date, tomorrow.times[0])
        }
    }

    fun cancel(context: Context, prayerIndex: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AdzanReceiver::class.java).apply { action = ACTION_ADZAN }
        val pending = PendingIntent.getBroadcast(
            context, prayerIndex, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.cancel(pending)
    }

    /** Apakah alarm untuk sholat ini SUDAH terpasang di AlarmManager?
     * Dipakai penanda status alarm di MainActivity — FLAG_NO_CREATE
     * mengembalikan null bila tidak ada alarm yang terdaftar. */
    fun isAlarmScheduled(context: Context, prayerIndex: Int): Boolean {
        val intent = Intent(context, AdzanReceiver::class.java).apply { action = ACTION_ADZAN }
        val pending = PendingIntent.getBroadcast(
            context, prayerIndex, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        return pending != null
    }

    private fun setAlarm(context: Context, prayerIndex: Int, date: LocalDate, time: LocalDateTime) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AdzanReceiver::class.java).apply {
            action = ACTION_ADZAN
            putExtra(EXTRA_PRAYER_INDEX, prayerIndex)
            putExtra(EXTRA_DATE, date.toString())
        }
        val pending = PendingIntent.getBroadcast(
            context, prayerIndex, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val trigger = PrayerTimesHelper.toEpochMillis(time)
        // Intent yang dibuka bila ikon alarm di bilah status diketuk.
        val showIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            // UTAMA (v1.5.7): setAlarmClock — paling andal, tanpa izin
            // alarm-tepat, menembus Doze + OEM, dan memberi izin
            // sementara menyalakan foreground service saat berbunyi.
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, showIntent), pending)
        } catch (e: Exception) {
            Log.e("AdzanScheduler", "setAlarmClock gagal, jatuh ke exact/inexact", e)
            try {
                val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    alarmManager.canScheduleExactAlarms()
                } else {
                    true
                }
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                } else {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, trigger, pending)
                }
            } catch (e2: Exception) {
                Log.e("AdzanScheduler", "semua cara pasang alarm gagal", e2)
            }
        }
    }
}
