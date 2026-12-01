package id.arrumy.adzan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import java.io.File
import java.time.LocalDate

/**
 * Layanan latar (foreground) yang memutar suara adzan.
 *
 * Dipicu AdzanReceiver pada waktu sholat. startForeground() dipanggil
 * SEGERA (sebelum decode) supaya sistem tidak mematikan layanan.
 * Suara diputar lewat MediaPlayer dengan USAGE_ALARM agar terdengar
 * walau HP dalam mode senyap, dan WakeLock parsial menjaga CPU tetap
 * hidup selama adzan berkumandang. Sesudah selesai, jadwalkan sholat
 * berikutnya lalu berhenti sendiri.
 *
 * v1.5.7 — kegagalan putar TIDAK LAGI DITUTUP DIAM-DIAM: tiap kegagalan
 * dicatat (Log.e), cache MP3 yang rusak dihapus lalu decode ulang dari
 * res/raw dan dicoba sekali lagi, dan bila tetap gagal pengguna diberi
 * tahu lewat notifikasi (bukan diam). Penyebab bisu v1.5.5 tidak bisa
 * dibuktikan dari diff APK — rantai alarm→receiver→service terbukti
 * jalan (notifikasi tampil), jadi gagalnya di thread putar ini, yang
 * dulu menelan semua pengecualian tanpa jejak.
 */
class AdzanService : Service() {
    companion object {
        const val CHANNEL_ID = "adzan"
        const val NOTIF_ID = 1
        const val NOTIF_ID_FAILURE = 3
        const val EXTRA_TEST_VOICE = "test_voice"
        private const val TAG = "AdzanService"
    }

    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prayerIndex = intent?.getIntExtra(AdzanScheduler.EXTRA_PRAYER_INDEX, -1) ?: -1
        val testVoice = intent?.getIntExtra(EXTRA_TEST_VOICE, -1) ?: -1
        val dateStr = intent?.getStringExtra(AdzanScheduler.EXTRA_DATE)
        val date = try {
            if (dateStr != null) LocalDate.parse(dateStr) else LocalDate.now()
        } catch (e: Exception) {
            LocalDate.now()
        }

        // Tentukan suara + nama sholat.
        val (voiceNumber, prayerName) = when {
            testVoice in 1..12 -> testVoice to "Tes Bunyi"
            prayerIndex in 0..4 -> {
                val dayOfYear = date.dayOfYear
                VoiceStore.voiceNumberFor(prayerIndex, dayOfYear) to AdzanScheduler.PRAYER_NAMES[prayerIndex]
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val voice = VoiceStore.voiceByNumber(voiceNumber)

        // Notifikasi foreground — WAJIB sebelum pekerjaan berat.
        try {
            startForeground(NOTIF_ID, buildNotification(prayerName, voice.display))
        } catch (e: Exception) {
            Log.e(TAG, "startForeground gagal untuk $prayerName", e)
            stopSelf()
            return START_NOT_STICKY
        }

        // Decode (bila belum di-cache) + putar di thread latar supaya
        // startForeground tidak tertunda.
        Thread {
            val played = playWithRetry(voice)
            if (!played) {
                // Bila tetap gagal: beri tahu pengguna, jangan diam.
                Log.e(TAG, "adzan $prayerName gagal berbunyi sesudah 2 percobaan")
                showFailureNotification(prayerName, voice.display)
                onPlaybackDone()
            }
            // Bila berhasil: onPlaybackDone dipanggil listener
            // selesai/galat MediaPlayer.
        }.start()

        return START_NOT_STICKY
    }

    /** Putar suara; bila gagal, hapus cache MP3 (mungkin rusak — decode
     * terpotong saat update / aplikasi dimatikan) lalu coba sekali lagi
     * dari res/raw. Kembalikan true bila suara mulai berbunyi. */
    private fun playWithRetry(voice: VoiceStore.Voice): Boolean {
        repeat(2) { attempt ->
            var mp: MediaPlayer? = null
            try {
                val file = VoiceStore.resolveFile(this, voice)
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Adzan:play").apply {
                    acquire(10 * 60 * 1000L)
                }
                mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build(),
                    )
                    setDataSource(file.absolutePath)
                    setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                    setOnCompletionListener {
                        onPlaybackDone()
                    }
                    setOnErrorListener { _, what, extra ->
                        Log.e(TAG, "MediaPlayer galat what=$what extra=$extra (${voice.display})")
                        onPlaybackDone()
                        true
                    }
                    prepare()
                }
                player = mp
                mp.start()
                Log.i(TAG, "memutar adzan: ${voice.display} (percobaan ${attempt + 1})")
                return true
            } catch (e: Exception) {
                Log.e(TAG, "gagal memutar ${voice.display} (percobaan ${attempt + 1})", e)
                try {
                    mp?.release()
                } catch (_: Exception) {
                }
                player = null
                try {
                    wakeLock?.release()
                } catch (_: Exception) {
                }
                wakeLock = null
                // Hapus cache supaya percobaan berikut decode ulang dari res/raw.
                try {
                    val cache = File(filesDir, "voice_%02d.mp3".format(voice.number))
                    if (cache.exists()) cache.delete()
                } catch (_: Exception) {
                }
            }
        }
        return false
    }

    /** Beri tahu pengguna bahwa adzan GAGAL berbunyi — jangan diam. */
    private fun showFailureNotification(prayerName: String, voiceDisplay: String) {
        try {
            val openApp = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(
                NOTIF_ID_FAILURE,
                builder
                    .setContentTitle("Adzan $prayerName gagal berbunyi")
                    .setContentText("Muadzin: $voiceDisplay — ketuk untuk membuka aplikasi")
                    .setContentIntent(openApp)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setAutoCancel(true)
                    .build(),
            )
        } catch (e: Exception) {
            Log.e(TAG, "gagal menampilkan notifikasi kegagalan", e)
        }
    }

    private fun onPlaybackDone() {
        Log.i(TAG, "pemutaran selesai, menjadwalkan sholat berikutnya")
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
        try {
            wakeLock?.release()
        } catch (e: Exception) {
        }
        wakeLock = null
        // Jadwalkan sholat berikutnya, lalu berhenti.
        AdzanScheduler.scheduleAll(this)
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
        try {
            wakeLock?.release()
        } catch (e: Exception) {
        }
        wakeLock = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Adzan",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Notifikasi saat adzan berkumandang"
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(prayerName: String, voiceDisplay: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Adzan $prayerName")
            .setContentText("Muadzin: $voiceDisplay")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setOngoing(true)
            .build()
    }
}
