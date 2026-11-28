package id.arrumy.adzan

import android.content.Context

/** Pengaturan aktif/nonaktif adzan per sholat (default semua AKTIF). */
object Prefs {
    private const val NAME = "adzan_prefs"

    /** Indeks sholat: 0=Subuh, 1=Dzuhur, 2=Ashar, 3=Maghrib, 4=Isya. */
    fun isEnabled(context: Context, prayerIndex: Int): Boolean {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getBoolean("enabled_$prayerIndex", true)
    }

    fun setEnabled(context: Context, prayerIndex: Int, enabled: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putBoolean("enabled_$prayerIndex", enabled).apply()
    }
}
