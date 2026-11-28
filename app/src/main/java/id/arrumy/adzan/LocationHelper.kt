package id.arrumy.adzan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import com.google.android.gms.location.LocationServices
import java.util.Locale

/**
 * Lokasi perangkat untuk waktu sholat berbasis GPS (v1.1).
 *
 * Urutan pengambilan lokasi terakhir:
 *   1. FusedLocationProviderClient.lastLocation (Play Services).
 *   2. LocationManager.getLastKnownLocation (GPS_PROVIDER, lalu NETWORK_PROVIDER).
 * Bila keduanya kosong, lokasi yang tersimpan tidak diubah (tetap Banjarmasin
 * bila belum pernah ada GPS).
 *
 * Nama kota diambil lewat Geocoder (di thread latar — Geocoder bisa
 * mengakses jaringan dan tidak boleh di thread utama). Bila Geocoder tidak
 * ada / gagal, label memakai koordinat. Hasil disimpan ke Prefs dan
 * dikembalikan lewat callback di thread utama.
 */
object LocationHelper {
    const val REQUEST_CODE = 200

    fun hasPermission(context: Context): Boolean {
        // checkSelfPermission ada sejak API 23; minSdk aplikasi 24, jadi aman.
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    /**
     * Ambil lokasi terakhir perangkat. Callback dipanggil di thread utama
     * dengan lokasi yang dipakai (baru bila didapat, atau yang tersimpan
     * bila tidak ada lokasi baru). Tidak pernah mengembalikan null.
     */
    fun fetchLocation(context: Context, onDone: (Prefs.Location) -> Unit) {
        val appContext = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())
        fun finish(location: Prefs.Location) {
            Prefs.setLocation(appContext, location)
            mainHandler.post { onDone(location) }
        }

        if (!hasPermission(appContext)) {
            finish(Prefs.getLocation(appContext))
            return
        }

        val fused = LocationServices.getFusedLocationProviderClient(appContext)
        try {
            fused.lastLocation
                .addOnSuccessListener { fusedLoc ->
                    if (fusedLoc != null) {
                        resolveLabel(appContext, fusedLoc.latitude, fusedLoc.longitude, true, ::finish)
                    } else {
                        fetchFromLocationManager(appContext, ::finish)
                    }
                }
                .addOnFailureListener {
                    fetchFromLocationManager(appContext, ::finish)
                }
        } catch (e: SecurityException) {
            fetchFromLocationManager(appContext, ::finish)
        } catch (e: Exception) {
            finish(Prefs.getLocation(appContext))
        }
    }

    /** Cadangan bila Fused kosong/gagal: lokasi terakhir LocationManager. */
    private fun fetchFromLocationManager(context: Context, finish: (Prefs.Location) -> Unit) {
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            for (provider in providers) {
                try {
                    @Suppress("MissingPermission")
                    val loc = lm.getLastKnownLocation(provider)
                    if (loc != null) {
                        resolveLabel(context, loc.latitude, loc.longitude, true, finish)
                        return
                    }
                } catch (e: SecurityException) {
                    // Izin dicabut di tengah jalan — lanjut ke cadangan.
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
        }
        finish(Prefs.getLocation(context))
    }

    /** Ubah koordinat jadi nama kota (latar), lalu simpan + kembalikan. */
    private fun resolveLabel(
        context: Context,
        latitude: Double,
        longitude: Double,
        isGps: Boolean,
        finish: (Prefs.Location) -> Unit,
    ) {
        Thread {
            val label = try {
                if (Geocoder.isPresent()) {
                    @Suppress("DEPRECATION")
                    val addresses = Geocoder(context, Locale.getDefault())
                        .getFromLocation(latitude, longitude, 1)
                    val address = addresses?.firstOrNull()
                    // locality = kota; bila kosong, pakai subAdminArea / adminArea.
                    address?.locality?.takeIf { it.isNotBlank() }
                        ?: address?.subAdminArea?.takeIf { it.isNotBlank() }
                        ?: address?.adminArea?.takeIf { it.isNotBlank() }
                        ?: formatCoords(latitude, longitude)
                } else {
                    formatCoords(latitude, longitude)
                }
            } catch (e: Exception) {
                formatCoords(latitude, longitude)
            }
            finish(Prefs.Location(latitude, longitude, label, isGps))
        }.start()
    }

    private fun formatCoords(latitude: Double, longitude: Double): String {
        return String.format(Locale.US, "%.2f, %.2f", latitude, longitude)
    }
}
