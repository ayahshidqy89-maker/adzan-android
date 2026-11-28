package id.arrumy.adzan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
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
 */
class AdzanService : Service() {
    companion object {
        const val CHANNEL_ID = "adzan"
        const val NOTIF_ID = 1
        const val EXTRA_TEST_VOICE = "test_voice"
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
        startForeground(NOTIF_ID, buildNotification(prayerName, voice.display))

        // Decode (bila belum di-cache) + putar di thread latar supaya
        // startForeground tidak tertunda.
        Thread {
            try {
                val file = VoiceStore.resolveFile(this, voice)
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Adzan:play").apply {
                    acquire(10 * 60 * 1000L)
                }
                val mp = MediaPlayer().apply {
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
                    setOnErrorListener { _, _, _ ->
                        onPlaybackDone()
                        true
                    }
                    prepare()
                }
                player = mp
                mp.start()
            } catch (e: Exception) {
                onPlaybackDone()
            }
        }.start()

        return START_NOT_STICKY
    }

    private fun onPlaybackDone() {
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
