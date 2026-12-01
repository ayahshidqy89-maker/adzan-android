package id.arrumy.adzan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/** Dipicu AlarmManager pada waktu sholat — meneruskan ke AdzanService. */
class AdzanReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "AdzanReceiver"
        /** Notifikasi darurat bila layanan adzan tidak bisa dinyalakan. */
        private const val NOTIF_ID_FALLBACK = 2
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AdzanScheduler.ACTION_ADZAN) return
        val prayerIndex = intent.getIntExtra(AdzanScheduler.EXTRA_PRAYER_INDEX, -1)
        if (prayerIndex !in 0..4) return
        val serviceIntent = Intent(context, AdzanService::class.java).apply {
            putExtra(AdzanScheduler.EXTRA_PRAYER_INDEX, prayerIndex)
            putExtra(AdzanScheduler.EXTRA_DATE, intent.getStringExtra(AdzanScheduler.EXTRA_DATE))
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (e: Exception) {
            // v1.5.7 — dulu pengecualian di sini (mis. larangan nyala
            // foreground service dari latar di Android 14+) membuat
            // adzan DIAM TOTAL tanpa jejak. Sekarang: catat + tampilkan
            // notifikasi supaya waktunya tetap terlihat pengguna.
            Log.e(TAG, "gagal menyalakan AdzanService untuk ${AdzanScheduler.PRAYER_NAMES[prayerIndex]}", e)
            showFallbackNotification(context, prayerIndex)
        }
    }

    /** Notifikasi "waktunya sudah tiba" bila layanan tidak bisa jalan —
     * lebih baik pengguna melihat waktunya daripada tidak tahu apa-apa. */
    private fun showFallbackNotification(context: Context, prayerIndex: Int) {
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    AdzanService.CHANNEL_ID,
                    "Adzan",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = "Notifikasi saat adzan berkumandang" }
                manager.createNotificationChannel(channel)
            }
            val name = AdzanScheduler.PRAYER_NAMES[prayerIndex]
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, AdzanService.CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            manager.notify(
                NOTIF_ID_FALLBACK,
                builder
                    .setContentTitle("Waktu $name sudah tiba")
                    .setContentText("Adzan tidak dapat diputar otomatis — buka aplikasi Adzan")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .build(),
            )
        } catch (e: Exception) {
            Log.e(TAG, "gagal menampilkan notifikasi darurat", e)
        }
    }
}

/** Sesudah HP dinyalakan ulang, jadwalkan kembali semua adzan. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AdzanScheduler.scheduleAll(context)
        }
    }
}

/** Sesudah aplikasi diperbarui, jadwalkan kembali semua adzan (v1.5.7).
 * Alarm bisa hilang saat update; tanpa ini adzan pertama sesudah update
 * tidak akan berbunyi sampai aplikasi dibuka. */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Log.i("AdzanReceiver", "aplikasi diperbarui — menjadwal ulang semua alarm")
            AdzanScheduler.scheduleAll(context)
        }
    }
}
