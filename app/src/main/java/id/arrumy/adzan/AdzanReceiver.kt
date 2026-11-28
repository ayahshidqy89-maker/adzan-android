package id.arrumy.adzan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** Dipicu AlarmManager pada waktu sholat — meneruskan ke AdzanService. */
class AdzanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AdzanScheduler.ACTION_ADZAN) return
        val prayerIndex = intent.getIntExtra(AdzanScheduler.EXTRA_PRAYER_INDEX, -1)
        if (prayerIndex !in 0..4) return
        val serviceIntent = Intent(context, AdzanService::class.java).apply {
            putExtra(AdzanScheduler.EXTRA_PRAYER_INDEX, prayerIndex)
            putExtra(AdzanScheduler.EXTRA_DATE, intent.getStringExtra(AdzanScheduler.EXTRA_DATE))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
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
