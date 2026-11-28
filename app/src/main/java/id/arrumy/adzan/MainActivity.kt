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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Layar utama (v1.2, polish premium): hijau tua + emas Arrumy.
 *
 * - Header bermerek: logo resmi Arrumy + "Adzan" + subjudul "WAKTU SHOLAT •
 *   ARRUMY" — identitas aplikasi langsung terlihat.
 * - Lokasi GPS: baris lokasi + lencana GPS/CADANGAN + tombol Perbarui lokasi.
 * - Kartu hero: label "SHOLAT BERIKUTNYA", nama + waktu, hitung mundur besar
 *   (angka tabular) + satuan jam/menit/detik, pembatas, muadzin.
 * - Daftar lima sholat dalam kartu; kartu berikutnya ditandai lencana
 *   "● BERIKUTNYA" + garis emas + gradien — bukan cuma garis.
 * - Tombol Tes Bunyi (gradien emas) + keterangan.
 * - Izin penting dikelompokkan dalam satu kartu (baris + pembatas);
 *   tombol aksi hanya tampil bila izin belum aktif.
 * - Latar layar gradien halus (bg_root) — kedalaman tanpa ramai.
 *
 * Gerak: hitung mundur berdetak tiap detik (elemen hidup); kartu hero
 * memudar halus saat sholat berikutnya berganti. Tanpa animasi berlebihan.
 */
class MainActivity : Activity() {

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var locationView: TextView
    private lateinit var locationBadge: TextView
    private lateinit var nextNameView: TextView
    private lateinit var nextTimeView: TextView
    private lateinit var countdownView: TextView
    private lateinit var nextVoiceView: TextView
    private lateinit var heroCard: LinearLayout
    private lateinit var exactAlarmValue: TextView
    private lateinit var batteryValue: TextView
    private lateinit var notifValue: TextView
    private lateinit var exactAlarmButton: Button
    private lateinit var batteryButton: Button
    private lateinit var notifButton: Button
    private val rowCards = mutableListOf<LinearLayout>()
    private val rowTimeViews = mutableListOf<TextView>()
    private val rowVoiceViews = mutableListOf<TextView>()
    private val rowBadgeViews = mutableListOf<TextView>()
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
        if (loc.isGps) {
            locationView.text = "Lokasi: ${loc.label}"
            locationBadge.text = "GPS"
            locationBadge.setTextColor(getColor(R.color.arrumy_gold))
        } else {
            locationView.text = "Lokasi: ${loc.label} (cadangan)"
            locationBadge.text = "CADANGAN"
            locationBadge.setTextColor(getColor(R.color.arrumy_warn))
        }
    }

    // ---------- UI ----------

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics,
        ).toInt()

    private fun buildUi() {
        val gold = getColor(R.color.arrumy_gold)
        val goldLight = getColor(R.color.arrumy_gold_light)
        val textColor = getColor(R.color.arrumy_text)
        val soft = getColor(R.color.arrumy_text_soft)
        val onGold = getColor(R.color.arrumy_on_gold)
        val line = getColor(R.color.arrumy_line)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(24))
        }
        val scroll = ScrollView(this).apply {
            background = getDrawable(R.drawable.bg_root)
            addView(root)
        }

        // Header bermerek: logo Arrumy + judul + subjudul.
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
        }
        headerRow.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher_foreground)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
            contentDescription = "Logo Arrumy"
        })
        val titleBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        titleBlock.addView(TextView(this).apply {
            this.text = "Adzan"
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(gold)
        })
        titleBlock.addView(TextView(this).apply {
            this.text = "WAKTU SHOLAT • ARRUMY"
            textSize = 11f
            setTextColor(soft)
            letterSpacing = 0.15f
            setPadding(0, dp(2), 0, 0)
        })
        headerRow.addView(titleBlock)
        root.addView(headerRow)

        // Baris lokasi + lencana GPS/CADANGAN + tombol perbarui.
        val locationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(20))
        }
        locationView = TextView(this).apply {
            textSize = 14f
            setTextColor(soft)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        locationRow.addView(locationView)
        locationBadge = TextView(this).apply {
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.12f
            background = getDrawable(R.drawable.btn_outline)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            val badgeParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            badgeParams.marginEnd = dp(8)
            layoutParams = badgeParams
        }
        locationRow.addView(locationBadge)
        val refreshLocButton = Button(this).apply {
            this.text = "Perbarui"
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
            setPadding(dp(20), dp(18), dp(20), dp(20))
            val heroParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            heroParams.bottomMargin = dp(20)
            layoutParams = heroParams
        }
        heroCard.addView(TextView(this).apply {
            this.text = "SHOLAT BERIKUTNYA"
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.18f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        })
        // Nama + waktu sholat berikutnya (satu baris, tengah).
        val nextRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        nextNameView = TextView(this).apply {
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
        }
        nextRow.addView(nextNameView)
        nextRow.addView(TextView(this).apply {
            this.text = "  •  "
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(gold)
        })
        nextTimeView = TextView(this).apply {
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(gold)
        }
        nextRow.addView(nextTimeView)
        heroCard.addView(nextRow)
        countdownView = TextView(this).apply {
            textSize = 48f
            // Monospace = angka tabular, lebar tidak berubah tiap detik.
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(gold)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, dp(2))
        }
        heroCard.addView(countdownView)
        heroCard.addView(TextView(this).apply {
            this.text = "jam   •   menit   •   detik"
            textSize = 11f
            setTextColor(soft)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        })
        // Pembatas tipis sebelum muadzin.
        heroCard.addView(View(this).apply {
            setBackgroundColor(line)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1),
            ).apply {
                leftMargin = dp(8)
                rightMargin = dp(8)
                bottomMargin = dp(12)
            }
        })
        nextVoiceView = TextView(this).apply {
            textSize = 14f
            setTextColor(soft)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        heroCard.addView(nextVoiceView)
        root.addView(heroCard)

        // Tombol Tes Bunyi — emas, penuh lebar + keterangan.
        root.addView(Button(this).apply {
            this.text = "Tes Bunyi"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onGold)
            background = getDrawable(R.drawable.btn_gold)
            minHeight = dp(54)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { testSound() }
        })
        root.addView(TextView(this).apply {
            this.text = "Memutar suara adzan sholat berikutnya"
            textSize = 12f
            setTextColor(soft)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        })

        // Daftar lima sholat.
        root.addView(TextView(this).apply {
            this.text = "Jadwal hari ini"
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, dp(24), 0, dp(12))
        })
        for (i in 0..4) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = getDrawable(R.drawable.card_bg)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                params.bottomMargin = dp(12)
                layoutParams = params
            }
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val badgeView = TextView(this).apply {
                this.text = "● BERIKUTNYA"
                textSize = 10f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(gold)
                letterSpacing = 0.12f
                visibility = View.GONE
                setPadding(0, 0, 0, dp(2))
            }
            left.addView(badgeView)
            val nameView = TextView(this).apply {
                this.text = AdzanScheduler.PRAYER_NAMES[i]
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(textColor)
            }
            left.addView(nameView)
            val voiceView = TextView(this).apply {
                textSize = 12f
                setTextColor(soft)
                setPadding(0, dp(2), 0, 0)
            }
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
                // Warna toggle selaras tema: emas terang saat aktif, rel lebih
                // terang supaya tombolnya terbaca (bukan cuma titik emas).
                thumbTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(goldLight, Color.parseColor("#B8CFC2")),
                )
                trackTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(Color.parseColor("#A9861F"), Color.parseColor("#3A6B52")),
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
            rowBadgeViews.add(badgeView)
        }

        // Izin penting — dikelompokkan dalam satu kartu.
        root.addView(TextView(this).apply {
            this.text = "Izin penting"
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
            setPadding(0, dp(20), 0, dp(2))
        })
        root.addView(TextView(this).apply {
            this.text = "Supaya adzan tetap bunyi walau HP tidur"
            textSize = 12f
            setTextColor(soft)
            setPadding(0, 0, 0, dp(12))
        })
        val permCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.card_bg)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val alarmRow = buildPermissionRow("Alarm tepat waktu", "Aktifkan") { openExactAlarmSettings() }
        exactAlarmValue = alarmRow.second
        exactAlarmButton = alarmRow.third
        permCard.addView(alarmRow.first)
        permCard.addView(dividerView())
        val batteryRow = buildPermissionRow("Abaikan optimasi baterai", "Izinkan") { openBatterySettings() }
        batteryValue = batteryRow.second
        batteryButton = batteryRow.third
        permCard.addView(batteryRow.first)
        permCard.addView(dividerView())
        val notifRow = buildPermissionRow("Notifikasi", "Aktifkan") { requestNotificationPermissionIfNeeded() }
        notifValue = notifRow.second
        notifButton = notifRow.third
        permCard.addView(notifRow.first)
        root.addView(permCard)
        root.addView(TextView(this).apply {
            this.text = "Catatan: bila alarm tepat waktu tidak diaktifkan, adzan bisa terlambat. " +
                "Bila optimasi baterai tidak diabaikan, sistem bisa menunda adzan saat HP tidur."
            textSize = 12f
            setTextColor(soft)
            setPadding(0, dp(16), 0, 0)
        })

        setContentView(scroll)
    }

    /** Satu baris izin: judul + nilai dinamis + tombol aksi ringkas. */
    private fun buildPermissionRow(
        title: String,
        buttonLabel: String,
        onClick: () -> Unit,
    ): Triple<LinearLayout, TextView, Button> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        left.addView(TextView(this).apply {
            this.text = title
            textSize = 14f
            setTextColor(getColor(R.color.arrumy_text))
        })
        val valueView = TextView(this).apply {
            textSize = 12f
            setTextColor(getColor(R.color.arrumy_text_soft))
            setPadding(0, dp(2), 0, 0)
        }
        left.addView(valueView)
        row.addView(left)
        val button = Button(this).apply {
            text = buttonLabel
            textSize = 12f
            setTextColor(getColor(R.color.arrumy_gold))
            background = getDrawable(R.drawable.btn_outline)
            minHeight = dp(40)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener { onClick() }
        }
        row.addView(button)
        return Triple(row, valueView, button)
    }

    /** Pembatas tipis antar-baris dalam kartu izin. */
    private fun dividerView(): View = View(this).apply {
        setBackgroundColor(getColor(R.color.arrumy_line))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1),
        )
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
            // Sorot kartu sholat berikutnya: garis emas + lencana.
            val isNext = next != null && next.index == i
            rowCards[i].background = getDrawable(
                if (isNext) R.drawable.card_bg_next else R.drawable.card_bg,
            )
            rowBadgeViews[i].visibility = if (isNext) View.VISIBLE else View.GONE
        }
    }

    private fun updateNextPrayer() {
        val next = AdzanScheduler.nextPrayer(this)
        if (next == null) {
            nextNameView.text = "Semua adzan hari ini sudah lewat"
            nextTimeView.text = ""
            countdownView.text = ""
            nextVoiceView.text = ""
            lastNextIndex = -1
            return
        }
        val name = AdzanScheduler.PRAYER_NAMES[next.index]
        nextNameView.text = name
        nextTimeView.text = next.time.format(timeFmt)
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
        exactAlarmValue.text = if (canExact) "AKTIF" else "BELUM AKTIF — adzan bisa terlambat"
        exactAlarmValue.setTextColor(if (canExact) okColor else warnColor)
        exactAlarmButton.visibility = if (canExact) View.GONE else View.VISIBLE

        // Optimasi baterai.
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        batteryValue.text = if (ignoring) "AKTIF" else "BELUM — sistem bisa menunda adzan"
        batteryValue.setTextColor(if (ignoring) okColor else warnColor)
        batteryButton.visibility = if (ignoring) View.GONE else View.VISIBLE

        // Notifikasi (Android 13+).
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        notifValue.text = if (notifOk) "AKTIF" else "BELUM AKTIF"
        notifValue.setTextColor(if (notifOk) okColor else warnColor)
        notifButton.visibility = if (notifOk) View.GONE else View.VISIBLE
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
