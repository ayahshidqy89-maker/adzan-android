package id.arrumy.adzan

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Layar utama: lima waktu sholat hari ini (Banjarmasin), sholat berikutnya +
 * hitung mundur, suara muadzin yang akan bunyi, tombol Tes Bunyi, dan
 * pengaturan aktif/nonaktif adzan per sholat.
 */
class MainActivity : Activity() {

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var nextPrayerView: TextView
    private lateinit var countdownView: TextView
    private lateinit var nextVoiceView: TextView
    private lateinit var exactAlarmStatus: TextView
    private lateinit var batteryStatus: TextView
    private lateinit var notifStatus: TextView
    private val rowTimeViews = mutableListOf<TextView>()
    private val rowVoiceViews = mutableListOf<TextView>()

    private val countdownRunnable = object : Runnable {
        override fun run() {
            updateNextPrayer()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        // Pasang alarm begitu aplikasi dibuka.
        AdzanScheduler.scheduleAll(this)
        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        AdzanScheduler.scheduleAll(this)
        refreshPrayerList()
        refreshPermissionViews()
        handler.removeCallbacks(countdownRunnable)
        handler.post(countdownRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(countdownRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacks(countdownRunnable)
        super.onDestroy()
    }

    // ---------- UI ----------

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        val scroll = ScrollView(this).apply { addView(root) }

        root.addView(TextView(this).apply {
            text = "Adzan — Banjarmasin"
            textSize = 24f
            setPadding(0, 0, 0, 8)
        })
        root.addView(TextView(this).apply {
            text = "Waktu sholat dihitung otomatis (metode SINGAPORE, mazhab Syafi'i, kalibrasi Banjarmasin)."
            textSize = 13f
            setPadding(0, 0, 0, 16)
        })

        nextPrayerView = TextView(this).apply { textSize = 18f }
        countdownView = TextView(this).apply { textSize = 32f; gravity = Gravity.CENTER_HORIZONTAL }
        nextVoiceView = TextView(this).apply { textSize = 14f; setPadding(0, 0, 0, 8) }
        root.addView(nextPrayerView)
        root.addView(countdownView)
        root.addView(nextVoiceView)

        // Tombol Tes Bunyi — memutar suara sholat berikutnya.
        root.addView(Button(this).apply {
            text = "Tes Bunyi"
            setOnClickListener { testSound() }
        })

        // Daftar lima sholat.
        root.addView(TextView(this).apply {
            text = "Jadwal hari ini"
            textSize = 16f
            setPadding(0, 24, 0, 8)
        })
        for (i in 0..4) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 6, 0, 6)
            }
            val nameView = TextView(this).apply {
                text = AdzanScheduler.PRAYER_NAMES[i]
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val timeView = TextView(this).apply {
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                gravity = Gravity.CENTER
            }
            val voiceView = TextView(this).apply {
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f)
            }
            val toggle = Switch(this).apply {
                isChecked = Prefs.isEnabled(this@MainActivity, i)
                setOnCheckedChangeListener { _, checked ->
                    Prefs.setEnabled(this@MainActivity, i, checked)
                    AdzanScheduler.scheduleAll(this@MainActivity)
                    refreshPrayerList()
                    Toast.makeText(
                        this@MainActivity,
                        "Adzan ${AdzanScheduler.PRAYER_NAMES[i]} ${if (checked) "diaktifkan" else "dimatikan"}",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            row.addView(nameView)
            row.addView(timeView)
            row.addView(voiceView)
            row.addView(toggle)
            root.addView(row)
            rowTimeViews.add(timeView)
            rowVoiceViews.add(voiceView)
        }

        // Izin-izin penting.
        root.addView(TextView(this).apply {
            text = "Izin penting (supaya adzan tetap bunyi)"
            textSize = 16f
            setPadding(0, 24, 0, 8)
        })
        exactAlarmStatus = TextView(this).apply { textSize = 14f }
        root.addView(exactAlarmStatus)
        root.addView(Button(this).apply {
            text = "Aktifkan alarm tepat waktu"
            setOnClickListener { openExactAlarmSettings() }
        })
        batteryStatus = TextView(this).apply { textSize = 14f; setPadding(0, 12, 0, 0) }
        root.addView(batteryStatus)
        root.addView(Button(this).apply {
            text = "Izinkan berjalan di latar (abaikan optimasi baterai)"
            setOnClickListener { openBatterySettings() }
        })
        notifStatus = TextView(this).apply { textSize = 14f; setPadding(0, 12, 0, 0) }
        root.addView(notifStatus)
        root.addView(Button(this).apply {
            text = "Aktifkan notifikasi"
            setOnClickListener { requestNotificationPermissionIfNeeded() }
        })
        root.addView(TextView(this).apply {
            text = "Catatan: bila alarm tepat waktu tidak diaktifkan, adzan bisa terlambat. " +
                "Bila optimasi baterai tidak diabaikan, sistem bisa menunda adzan saat HP tidur."
            textSize = 12f
            setPadding(0, 16, 0, 0)
        })

        setContentView(scroll)
    }

    // ---------- Data ----------

    private fun refreshPrayerList() {
        val today = PrayerTimesHelper.today()
        for (i in 0..4) {
            rowTimeViews[i].text = today.times[i].format(timeFmt)
            val voiceNumber = VoiceStore.voiceNumberFor(i, today.dayOfYear)
            val voice = VoiceStore.voiceByNumber(voiceNumber)
            rowVoiceViews[i].text = voice.display
        }
    }

    private fun updateNextPrayer() {
        val next = AdzanScheduler.nextPrayer(this)
        if (next == null) {
            nextPrayerView.text = "Semua adzan hari ini sudah lewat"
            countdownView.text = ""
            nextVoiceView.text = ""
            return
        }
        val name = AdzanScheduler.PRAYER_NAMES[next.index]
        nextPrayerView.text = "Sholat berikutnya: $name — ${next.time.format(timeFmt)}"
        val now = PrayerTimesHelper.now()
        val remaining = Duration.between(now, next.time)
        val totalSeconds = maxOf(0L, remaining.seconds)
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        countdownView.text = String.format("%02d:%02d:%02d", h, m, s)
        val voiceNumber = VoiceStore.voiceNumberFor(next.index, next.dayOfYear)
        val voice = VoiceStore.voiceByNumber(voiceNumber)
        nextVoiceView.text = "Muadzin: ${voice.display}"
    }

    private fun testSound() {
        val next = AdzanScheduler.nextPrayer(this) ?: run {
            Toast.makeText(this, "Tidak ada sholat berikutnya", Toast.LENGTH_SHORT).show()
            return
        }
        val voiceNumber = VoiceStore.voiceNumberFor(next.index, next.dayOfYear)
        val intent = Intent(this, AdzanService::class.java).apply {
            putExtra(AdzanService.EXTRA_TEST_VOICE, voiceNumber)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        val voice = VoiceStore.voiceByNumber(voiceNumber)
        Toast.makeText(this, "Memutar: ${voice.display}", Toast.LENGTH_SHORT).show()
    }

    // ---------- Izin ----------

    private fun refreshPermissionViews() {
        // Alarm tepat waktu (Android 12+).
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else {
            true
        }
        exactAlarmStatus.text = "Alarm tepat waktu: " + if (canExact) "AKTIF" else "BELUM AKTIF — adzan bisa terlambat"

        // Optimasi baterai.
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        batteryStatus.text = "Abaikan optimasi baterai: " + if (ignoring) "AKTIF" else "BELUM — sistem bisa menunda adzan"

        // Notifikasi (Android 13+).
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        notifStatus.text = "Notifikasi: " + if (notifOk) "AKTIF" else "BELUM AKTIF"
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
            }
        }
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
            } catch (e: Exception) {
                Toast.makeText(this, "Buka Pengaturan > Aplikasi > Adzan > Alarm", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, "Android ini tidak butuh izin alarm tepat waktu", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openBatterySettings() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Buka Pengaturan > Baterai > Adzan > Jangan optimalkan", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshPermissionViews()
    }
}
