package id.arrumy.adzan

import android.content.Context

/** Pengaturan aplikasi (SharedPreferences). */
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

    // ---------- Lokasi (v1.1) ----------
    // Lokasi yang dipakai menghitung waktu sholat. Default: Banjarmasin
    // (dipakai bila izin lokasi ditolak atau lokasi belum pernah didapat).

    data class Location(
        val latitude: Double,
        val longitude: Double,
        /** Nama yang ditampilkan, mis. "Banjarmasin" atau "-3,32, 114,59". */
        val label: String,
        /** true = dari GPS perangkat; false = cadangan Banjarmasin. */
        val isGps: Boolean,
    )

    fun getLocation(context: Context): Location {
        val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        return Location(
            latitude = prefs.getFloat("loc_lat", PrayerTimesHelper.BANJARMASIN_LAT.toFloat()).toDouble(),
            longitude = prefs.getFloat("loc_lon", PrayerTimesHelper.BANJARMASIN_LON.toFloat()).toDouble(),
            label = prefs.getString("loc_label", "Banjarmasin") ?: "Banjarmasin",
            isGps = prefs.getBoolean("loc_is_gps", false),
        )
    }

    fun setLocation(context: Context, location: Location) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putFloat("loc_lat", location.latitude.toFloat())
            .putFloat("loc_lon", location.longitude.toFloat())
            .putString("loc_label", location.label)
            .putBoolean("loc_is_gps", location.isGps)
            .apply()
    }

    // ---------- Izin lokasi (v1.5.5) ----------
    // Menandai izin lokasi sudah pernah diminta, supaya bila izin ditolak
    // permanen aplikasi tidak meminta ulang (lihat MainActivity
    // .refreshLocation — guard app-store-compliance 29 Nov 2026).

    fun wasLocationPermissionRequested(context: Context): Boolean {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getBoolean("loc_perm_requested", false)
    }

    fun setLocationPermissionRequested(context: Context, requested: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putBoolean("loc_perm_requested", requested).apply()
    }
}
