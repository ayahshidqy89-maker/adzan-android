package id.arrumy.adzan

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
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
 * Layar utama (v1.1, desain ulang): hijau tua + emas Arrumy, tenang dan elegan.
 *
 * - Kartu hero: sholat berikutnya + hitung mundur besar (angka tabular,
 *   tidak melompat) + muadzin yang akan bunyi.
 * - Lokasi GPS: baris lokasi (nama kota / koordinat / "Banjarmasin (cadangan)")
 *   + tombol Perbarui lokasi. Waktu sholat mengikuti posisi HP; bila izin
 *   ditolak / lokasi tidak ada, jatuh ke Banjarmasin.
 * - Daftar lima sholat dalam kartu (yang berikutnya disorot garis emas),
 *   masing-masing dengan waktu, muadzin, dan toggle.
 * - Tombol Tes Bunyi (emas) + status/tombol izin (alarm, baterai, notifikasi).
 *
 * Gerak: hitung mundur berdetak tiap detik (elemen hidup); kartu hero
 * memudar halus saat sholat berikutnya berganti. Tanpa animasi berlebihan.
 */
class MainActivity : Activity() {

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var locationView: TextView
    private lateinit var nextPrayerView: TextView
    private lateinit var countdownView: TextView
    private lateinit var nextVoiceView: TextView
    private lateinit var heroCard: LinearLayout
    private lateinit var exactAlarmStatus: TextView
    private lateinit var batteryStatus: TextView
    private lateinit var notifStatus: TextView
    private val rowCards = mutableListOf<LinearLayout>()
    private val rowTimeViews = mutableListOf<TextView>()
    private val rowVoiceViews = mutableListOf<TextView>()
    private var lastNextIndex: Int = -1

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
        // Lokasi: minta izin bila belum ada, lalu ambil lokasi terakhir.
        refreshLocation()
    }

    override fun onResume() {
        super.onResume()
        AdzanScheduler.scheduleAll(this)
        refreshPrayerList()
        refreshPermissionViews()
        refreshLocationLabel()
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

    // ---------- Lokasi ----------

    private fun refreshLocation() {
        if (!LocationHelper.hasPermission(this)) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
                LocationHelper.REQUEST_CODE,
            )
            refreshLocationLabel()
            return
        }
        LocationHelper.fetchLocation(this) {
            // Lokasi baru didapat / berubah — hitung ulang + jadwal ulang alarm.
            refreshLocationLabel()
            refreshPrayerList()
            AdzanScheduler.scheduleAll(this)
        }
    }

    private fun refreshLocationLabel() {
        val loc = Prefs.getLocation(this)
        locationView.text = if (loc.isGps) {
            "Lokasi: ${loc.label}"
        } else {
            "Lokasi: ${loc.label} (cadangan)"
        }
    }

    // ---------- UI ----------

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics,
        ).toInt()

    private fun buildUi() {
        val bg = getColor(R.color.arrumy_bg)
        val gold = getColor(R.color.arrumy_gold)
        val textColor = getColor(R.color.arrumy_text)
        val soft = getColor(R.color.arrumy_text_soft)
        val onGold = getColor(R.color.arrumy_on_gold)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        }

        // Judul + lokasi.
        root.addView(TextView(this).apply {
            this.text = "Adzan"
            textSize = 30f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(gold)
            setPadding(0, 0, 0, dp(2))
        })
        val locationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }
        locationView = TextView(this).apply {
            textSize = 14f
            setTextColor(soft)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        locationRow.addView(locationView)
        val refreshLocButton = Button(this).apply {
            this.text = "Perbarui lokasi"
            textSize = 12f
            setTextColor(gold)
            background = getDrawable(R.drawable.btn_outline)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minHeight = dp(40)
            setOnClickListener { refreshLocation() }
        }
        locationRow.addView(refreshLocButton)
        root.addView(locationRow)

        // Kartu hero — sholat berikutnya.
        heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.card_bg_next)
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        nextPrayerView = TextView(this).apply {
            textSize = 18f
            setTextColor(textColor)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        countdownView = TextView(this).apply {
            textSize = 44f
            // Monospace = angka tabular, lebar tidak berubah tiap detik.
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(gold)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        nextVoiceView = TextView(this).apply {
            textSize = 14f
            setTextColor(soft)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        heroCard.addView(nextPrayerView)
        heroCard.addView(countdownView)
        heroCard.addView(nextVoiceView)
        root.addView(heroCard)

        // Tombol Tes Bunyi — emas, penuh lebar.
        root.addView(Button(this).apply {
            this.text = "Tes Bunyi"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onGold)
            background = getDrawable(R.drawable.btn_gold)
            minHeight = dp(52)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            params.topMargin = dp(16)
            layoutParams = params
            setOnClickListener { testSound() }
        })

        // Daftar lima sholat.
        root.addView(TextView(this).apply {
            this.text = "Jadwal hari ini"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, dp(24), 0, dp(10))
        })
        for (i in 0..4) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = getDrawable(R.drawable.card_bg)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                params.bottomMargin = dp(10)
                layoutParams = params
            }
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val nameView = TextView(this).apply {
                this.text = AdzanScheduler.PRAYER_NAMES[i]
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(textColor)
            }
            val voiceView = TextView(this).apply {
                textSize = 12f
                setTextColor(soft)
                setPadding(0, dp(2), 0, 0)
            }
            left.addView(nameView)
            left.addView(voiceView)
            val timeView = TextView(this).apply {
                textSize = 20f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(textColor)
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, dp(8), 0)
            }
            val toggle = Switch(this).apply {
                isChecked = Prefs.isEnabled(this@MainActivity, i)
                // Warna toggle selaras tema: emas saat aktif.
                thumbTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(gold, Color.parseColor("#8AA396")),
                )
                trackTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(Color.parseColor("#7A5F14"), Color.parseColor("#2A5A44")),
                )
                minHeight = dp(48)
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
            card.addView(left)
            card.addView(timeView)
            card.addView(toggle)
            root.addView(card)
            rowCards.add(card)
            rowTimeViews.add(timeView)
            rowVoiceViews.add(voiceView)
        }

        // Izin-izin penting.
        root.addView(TextView(this).apply {
            this.text = "Izin penting (supaya adzan tetap bunyi)"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, dp(16), 0, dp(8))
        })
        exactAlarmStatus = TextView(this).apply { textSize = 14f; setTextColor(soft) }
        root.addView(exactAlarmStatus)
        root.addView(permissionButton("Aktifkan alarm tepat waktu") { openExactAlarmSettings() })
        batteryStatus = TextView(this).apply { textSize = 14f; setTextColor(soft); setPadding(0, dp(12), 0, 0) }
        root.addView(batteryStatus)
        root.addView(permissionButton("Izinkan berjalan di latar (abaikan optimasi baterai)") { openBatterySettings() })
        notifStatus = TextView(this).apply { textSize = 14f; setTextColor(soft); setPadding(0, dp(12), 0, 0) }
        root.addView(notifStatus)
        root.addView(permissionButton("Aktifkan notifikasi") { requestNotificationPermissionIfNeeded() })
        root.addView(TextView(this).apply {
            this.text = "Catatan: bila alarm tepat waktu tidak diaktifkan, adzan bisa terlambat. " +
                "Bila optimasi baterai tidak diabaikan, sistem bisa menunda adzan saat HP tidur."
            textSize = 12f
            setTextColor(soft)
            setPadding(0, dp(16), 0, 0)
        })

        setContentView(scroll)
    }

    private fun permissionButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 14f
            setTextColor(getColor(R.color.arrumy_gold))
            background = getDrawable(R.drawable.btn_outline)
            minHeight = dp(48)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            params.topMargin = dp(8)
            layoutParams = params
            setOnClickListener { onClick() }
        }
    }

    // ---------- Data ----------

    private fun refreshPrayerList() {
        val today = PrayerTimesHelper.today(this)
        val next = AdzanScheduler.nextPrayer(this)
        for (i in 0..4) {
            rowTimeViews[i].text = today.times[i].format(timeFmt)
            val voiceNumber = VoiceStore.voiceNumberFor(i, today.dayOfYear)
            val voice = VoiceStore.voiceByNumber(voiceNumber)
            rowVoiceViews[i].text = voice.display
            // Sorot kartu sholat berikutnya dengan garis emas.
            rowCards[i].background = getDrawable(
                if (next != null && next.index == i) R.drawable.card_bg_next else R.drawable.card_bg,
            )
        }
    }

    private fun updateNextPrayer() {
        val next = AdzanScheduler.nextPrayer(this)
        if (next == null) {
            nextPrayerView.text = "Semua adzan hari ini sudah lewat"
            countdownView.text = ""
            nextVoiceView.text = ""
            lastNextIndex = -1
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
        // Gerak halus: kartu hero memudar masuk saat sholat berikutnya berganti.
        if (next.index != lastNextIndex) {
            lastNextIndex = next.index
            heroCard.alpha = 0.4f
            heroCard.animate().alpha(1f).setDuration(400).start()
            refreshPrayerList()
        }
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
        val okColor = getColor(R.color.arrumy_ok)
        val warnColor = getColor(R.color.arrumy_warn)
        // Alarm tepat waktu (Android 12+).
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else {
            true
        }
        exactAlarmStatus.text = "Alarm tepat waktu: " + if (canExact) "AKTIF" else "BELUM AKTIF — adzan bisa terlambat"
        exactAlarmStatus.setTextColor(if (canExact) okColor else warnColor)

        // Optimasi baterai.
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        batteryStatus.text = "Abaikan optimasi baterai: " + if (ignoring) "AKTIF" else "BELUM — sistem bisa menunda adzan"
        batteryStatus.setTextColor(if (ignoring) okColor else warnColor)

        // Notifikasi (Android 13+).
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        notifStatus.text = "Notifikasi: " + if (notifOk) "AKTIF" else "BELUM AKTIF"
        notifStatus.setTextColor(if (notifOk) okColor else warnColor)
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
        when (requestCode) {
            LocationHelper.REQUEST_CODE -> {
                if (grantResults.isNotEmpty() && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                    // Izin lokasi diberikan — ambil lokasi lalu hitung ulang.
                    LocationHelper.fetchLocation(this) {
                        refreshLocationLabel()
                        refreshPrayerList()
                        AdzanScheduler.scheduleAll(this)
                    }
                } else {
                    // Ditolak — tetap Banjarmasin (cadangan).
                    Toast.makeText(
                        this,
                        "Izin lokasi ditolak — waktu sholat memakai Banjarmasin",
                        Toast.LENGTH_LONG,
                    ).show()
                    refreshLocationLabel()
                    refreshPrayerList()
                    AdzanScheduler.scheduleAll(this)
                }
            }
            else -> refreshPermissionViews()
        }
    }
}
