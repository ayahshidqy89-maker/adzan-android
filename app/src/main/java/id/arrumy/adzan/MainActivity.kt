package id.arrumy.adzan

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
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
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Layar utama v1.3 — tata letak REFERENSI (disetujui Imron 29 Nov 2026,
 * "Mantab", mockup hidden_files/icon-v12/mockup-ui-v13-font-L.png):
 * palet terang modern (mint + zamrud + emas), grid 2 kolom, BUSUR HARI
 * (5 titik, sholat berikutnya = titik emas menyala), kartu sholat
 * berikutnya DIISI gradien zamrud, box Syuruq/Dhuha (sel grid ke-6),
 * TANPA Tes Bunyi, NO SCROLL (muat 1 layar 720x1280).
 *
 * Font: Righteous (res/font/righteous.ttf, OFL) untuk SEMUA teks UI.
 * Liberation Mono (Typeface.MONOSPACE) HANYA untuk hitung mundur + waktu
 * di kartu grid + Syuruq/Dhuha. Waktu hero ("04:40") mengikuti mockup:
 * Righteous tebal emas (bukan mono).
 *
 * Ikon hias mockup (pin lokasi, matahari per sholat, alarm/baterai/lonceng)
 * TIDAK digambar di kode — teks, warna, susunan, dan semua informasi sudah
 * mengikuti mockup; ikon adalah tugas aset terpisah bila Imron memintanya.
 *
 * Gerak: hitung mundur berdetak tiap detik (elemen hidup); kartu hero
 * memudar halus saat sholat berikutnya berganti. Tanpa animasi berlebihan.
 */
class MainActivity : Activity() {

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var locationView: TextView
    private lateinit var dayArcView: DayArcView
    private lateinit var nextNameView: TextView
    private lateinit var nextDotView: TextView
    private lateinit var nextTimeView: TextView
    private lateinit var countdownView: TextView
    private lateinit var nextVoiceView: TextView
    private lateinit var heroCard: LinearLayout
    private lateinit var syuruqTimeView: TextView
    private lateinit var dhuhaTimeView: TextView
    private lateinit var alarmStatusView: TextView
    private lateinit var batteryStatusView: TextView
    private lateinit var notifStatusView: TextView
    private lateinit var alarmNextView: TextView
    private val rowCards = mutableListOf<LinearLayout>()
    private val rowNameViews = mutableListOf<TextView>()
    private val rowTimeViews = mutableListOf<TextView>()
    private val rowVoiceViews = mutableListOf<TextView>()
    private val rowToggles = mutableListOf<ToggleView>()
    private var lastNextIndex: Int = -1

    /** Font Righteous (res/font/righteous.ttf). getFont butuh API 26+;
     * di bawah itu jatuh ke DEFAULT supaya tidak crash (minSdk 24). */
    private val righteousFont: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                resources.getFont(R.font.righteous)
            } catch (_: Exception) {
                Typeface.DEFAULT
            }
        } else {
            Typeface.DEFAULT
        }
    }

    /** Terapkan Righteous ke satu TextView. Righteous hanya punya satu
     * bobot (Regular) — gaya BOLD disintesis Android (fake bold), sama
     * seperti render mockup yang memakai berkas yang sama untuk tebal. */
    private fun TextView.setRighteous(bold: Boolean = false) {
        setTypeface(righteousFont, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    /** Mono tebal (tabular) — hitung mundur + waktu di kartu + Syuruq/Dhuha. */
    private fun TextView.setMonoBold() {
        typeface = Typeface.MONOSPACE
        setTypeface(typeface, Typeface.BOLD)
    }

    private val countdownRunnable = object : Runnable {
        override fun run() {
            updateNextPrayer()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v1.5.8: kepala aplikasi menempel status bar di HP (API 35+,
        // edge-to-edge bawaan) — samakan warna bar + terapkan inset.
        applySystemBarStyle()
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
        refreshAlarmStatus()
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

    /**
     * v1.5.8 — perbaikan kepala aplikasi yang menempel status bar
     * (laporan Imron 2 Des 05:34, screenshot HP: jam 05.34 bertabrakan
     * lawan logo "Adzan"). Penyebab: targetSdk 36 → Android 15+
     * (API 35+) memaksa edge-to-edge: konten digambar DI BAWAH status
     * bar, dan root hanya punya padding atas 8dp. Perbaikan dua lapis:
     * (1) gaya bar sistem — warna status bar = latar atas (mint) +
     * ikon status gelap (latar terang); (2) inset — padding atas root
     * ditambah tinggi status bar, padding bawah ditambah tinggi
     * bilah navigasi (lihat listener di buildUi).
     * Di API < 35, statusBarColor/navBarColor tetap dihormati dan
     * systemWindowInset* memberi tinggi yang sama — satu kode untuk
     * semua API (minSdk 24).
     */
    private fun applySystemBarStyle() {
        window.statusBarColor = getColor(R.color.arrumy_bg)
        window.navigationBarColor = getColor(R.color.arrumy_bg_deep)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
    }

    // ---------- Lokasi ----------

    private fun refreshLocation() {
        if (!LocationHelper.hasPermission(this)) {
            // Ditolak permanen (sudah pernah diminta + sistem tidak lagi
            // menampilkan dialog) → JANGAN minta ulang; tetap cadangan
            // Banjarmasin dan beri tahu cara mengaktifkannya.
            if (Prefs.wasLocationPermissionRequested(this) &&
                !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
            ) {
                Toast.makeText(
                    this,
                    "Izin lokasi dimatikan — waktu sholat memakai Banjarmasin, aktifkan di Pengaturan bila perlu",
                    Toast.LENGTH_LONG,
                ).show()
                refreshLocationLabel()
                return
            }
            // Pernah ditolak tapi belum permanen → jelaskan dulu alasannya
            // sebelum meminta (guard app-store-compliance 29 Nov 2026).
            if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
                showPermissionRationale()
            }
            Prefs.setLocationPermissionRequested(this, true)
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

    /** Penjelasan singkat kenapa izin lokasi diminta, sebelum dialog sistem
     * muncul (nama harfiah ini juga yang dicari guard app-store-compliance). */
    private fun showPermissionRationale() {
        Toast.makeText(
            this,
            "Lokasi dipakai supaya waktu sholat mengikuti posisi HP; bila ditolak dipakai Banjarmasin",
            Toast.LENGTH_LONG,
        ).show()
    }

    private fun refreshLocationLabel() {
        // Mockup: hanya nama lokasi, tanpa awalan "Lokasi:" dan tanpa lencana
        // GPS/CADANGAN (dihapus di mockup — redundan; labelnya sendiri sudah
        // berasal dari GPS bila ada, atau cadangan Banjarmasin bila tidak).
        locationView.text = Prefs.getLocation(this).label
    }

    // ---------- UI ----------

    /** Tanggal Masehi hari ini, Indonesia: "Ahad, 29 November 2026". */
    private fun masehiDateString(): String {
        val now = java.time.LocalDate.now()
        val days = arrayOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Ahad")
        val months = arrayOf(
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember",
        )
        return "${days[now.dayOfWeek.value - 1]}, ${now.dayOfMonth} ${months[now.monthValue - 1]} ${now.year}"
    }

    /** Tanggal Hijriah hari ini (kalender sipil): "10 Jumadil Akhir 1448 H". */
    private fun hijriDateString(): String {
        val cal = android.icu.util.IslamicCalendar()
        val months = arrayOf(
            "Muharram", "Safar", "Rabiul Awal", "Rabiul Akhir", "Jumadil Awal",
            "Jumadil Akhir", "Rajab", "Sya'ban", "Ramadan", "Syawal", "Zulkaidah", "Zulhijah",
        )
        val day = cal.get(android.icu.util.Calendar.DAY_OF_MONTH)
        val month = cal.get(android.icu.util.Calendar.MONTH)
        val year = cal.get(android.icu.util.Calendar.YEAR)
        return "$day ${months[month]} $year H"
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics,
        ).toInt()

    private fun buildUi() {
        val emerald = getColor(R.color.arrumy_emerald)
        val goldSoft = getColor(R.color.arrumy_gold_soft)
        val textColor = getColor(R.color.arrumy_text)
        val soft = getColor(R.color.arrumy_text_soft)
        val whiteSoft = getColor(R.color.arrumy_white_soft)
        val white = Color.WHITE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.bg_root)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }

        // v1.5.8: dorong isi ke bawah status bar (dan ke atas bilah
        // navigasi) — tanpa ini kepala aplikasi menempel status bar
        // di API 35+ (edge-to-edge). Insets dikembalikan apa adanya
        // supaya view anak juga bisa memakainya.
        root.setOnApplyWindowInsetsListener { v, insets ->
            val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.statusBars()).top
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop
            }
            val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            v.setPadding(dp(16), dp(8) + top, dp(16), dp(8) + bottom)
            insets
        }

        // Header bermerek: logo emas 48dp (sudut membulat 12dp) + judul.
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            contentDescription = "Logo Arrumy"
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
                }
            }
            clipToOutline = true
        })
        val titleBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(10), 0, 0, 0)
        }
        titleBlock.addView(TextView(this).apply {
            this.text = "Adzan"
            textSize = 30f
            setRighteous(bold = true)
            setTextColor(emerald)
        })
        titleBlock.addView(TextView(this).apply {
            this.text = "WAKTU SHOLAT  •  ARRUMY"
            textSize = 10f
            setRighteous()
            setTextColor(soft)
            letterSpacing = 0.15f
            setPadding(0, dp(2), 0, 0)
        })
        headerRow.addView(titleBlock)
        root.addView(headerRow)
        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6),
            )
        })

        // Baris lokasi: nama lokasi + tombol teks "Perbarui" (tanpa lencana).
        val locationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        locationView = TextView(this).apply {
            textSize = 13f
            setRighteous()
            setTextColor(textColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        locationRow.addView(locationView)
        locationRow.addView(TextView(this).apply {
            this.text = "Perbarui"
            textSize = 11f
            setRighteous(bold = true)
            setTextColor(emerald)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener { refreshLocation() }
        })
        root.addView(locationRow)
        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6),
            )
        })

        // Kartu hero — sholat berikutnya (gradien zamrud + busur hari).
        heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.card_bg_next)
            elevation = dp(4).toFloat()
            setPadding(dp(16), dp(14), dp(16), dp(14))
            val heroParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            heroParams.bottomMargin = dp(10)
            layoutParams = heroParams
        }
        heroCard.addView(TextView(this).apply {
            this.text = "SHOLAT BERIKUTNYA"
            textSize = 10f
            setRighteous(bold = true)
            setTextColor(goldSoft)
            letterSpacing = 0.18f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(4))
        })
        dayArcView = DayArcView(this)
        heroCard.addView(dayArcView)
        // Nama + titik emas + waktu sholat berikutnya (satu baris, tengah).
        val nextRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(4), 0, 0)
        }
        nextNameView = TextView(this).apply {
            textSize = 22f
            setRighteous(bold = true)
            setTextColor(white)
        }
        nextRow.addView(nextNameView)
        nextDotView = TextView(this).apply {
            this.text = "  •  "
            textSize = 22f
            setRighteous(bold = true)
            setTextColor(goldSoft)
        }
        nextRow.addView(nextDotView)
        nextTimeView = TextView(this).apply {
            textSize = 22f
            // Mockup: waktu hero Righteous tebal emas (bukan mono).
            setRighteous(bold = true)
            setTextColor(goldSoft)
        }
        nextRow.addView(nextTimeView)
        heroCard.addView(nextRow)
        countdownView = TextView(this).apply {
            textSize = 40f
            // Monospace = angka tabular, lebar tidak berubah tiap detik.
            setMonoBold()
            setTextColor(white)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, 0)
        }
        heroCard.addView(countdownView)
        nextVoiceView = TextView(this).apply {
            textSize = 12f
            setRighteous()
            setTextColor(whiteSoft)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(3), 0, 0)
        }
        heroCard.addView(nextVoiceView)
        root.addView(heroCard)

        // Label seksi — huruf besar bertracking, abu-abu.
        root.addView(TextView(this).apply {
            this.text = "JADWAL HARI INI"
            textSize = 10f
            setRighteous(bold = true)
            setTextColor(soft)
            letterSpacing = 0.12f
            setPadding(0, 0, 0, dp(6))
        })

        // GRID 2 kolom x 3 baris: 5 sholat + box Syuruq/Dhuha (sel ke-6).
        // TANPA Tes Bunyi (dihapus — perintah Imron 29 Nov 07:38).
        for (row in 0..2) {
            val gridRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                // Baris grid MENGEMBANG (bobot 1) supaya isi layar memenuhi
                // layar tinggi tanpa ruang kosong di bawah (Imron 29 Nov).
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
                )
                if (row < 2) params.bottomMargin = dp(8)
                layoutParams = params
            }
            for (col in 0..1) {
                val idx = row * 2 + col
                val cell = if (idx < 5) buildPrayerCell(idx) else buildSyuruqCell()
                val cellParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f,
                )
                if (col == 0) cellParams.marginEnd = dp(8)
                cell.layoutParams = cellParams
                gridRow.addView(cell)
            }
            root.addView(gridRow)
        }
        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(10),
            )
        })

        // Izin: SATU baris ringkas — Alarm | Baterai | Notifikasi + status.
        // Ketuk segmen untuk membuka pengaturan bila izin belum aktif.
        val permCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = getDrawable(R.drawable.card_bg)
            elevation = dp(2).toFloat()
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(34),
            )
        }
        alarmStatusView = addPermSegment(permCard, "Alarm") { openExactAlarmSettings() }
        permCard.addView(permDivider())
        batteryStatusView = addPermSegment(permCard, "Baterai") { openBatterySettings() }
        permCard.addView(permDivider())
        notifStatusView = addPermSegment(permCard, "Notifikasi") { requestNotificationPermissionIfNeeded() }
        root.addView(permCard)
        // Penanda status alarm (v1.5.7): jam alarm berikutnya + apakah
        // alarmnya BENAR-BENAR terpasang di sistem — supaya adzan yang
        // diam ketahuan SEBELUM waktunya, bukan sesudahnya.
        alarmNextView = TextView(this).apply {
            textSize = 11f
            setRighteous()
            setTextColor(soft)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        root.addView(alarmNextView)

        // Kartu tanggal — Masehi + Hijriah (mengisi ruang bawah layar
        // tinggi; Imron 29 Nov: "kalo memang perlu tambahi, tambahi ja").
        val dateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = getDrawable(R.drawable.card_bg)
            elevation = dp(2).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
        }
        dateCard.addView(TextView(this).apply {
            text = masehiDateString()
            textSize = 13f
            setRighteous(bold = true)
            setTextColor(textColor)
            gravity = Gravity.CENTER_HORIZONTAL
        })
        dateCard.addView(TextView(this).apply {
            text = hijriDateString()
            textSize = 12f
            setRighteous()
            setTextColor(emerald)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, 0)
        })
        root.addView(dateCard)

        // NO SCROLL (mockup muat 1 layar 720x1280) — root langsung jadi konten.
        setContentView(root)
        // v1.5.8: paksa kirim inset begitu view menempel, supaya
        // padding status bar diterapkan sejak bingkai pertama.
        root.requestApplyInsets()
    }

    /** Satu sel kartu sholat di grid: waktu (kanan atas) + nama & toggle +
     * suara muadzin. Warna menyesuaikan kartu terisi/putih (lihat
     * refreshPrayerList). */
    private fun buildPrayerCell(index: Int): LinearLayout {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = getDrawable(R.drawable.card_bg)
            elevation = dp(2).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val timeView = TextView(this).apply {
            textSize = 15f
            setMonoBold()
            setTextColor(getColor(R.color.arrumy_emerald))
            gravity = Gravity.END
        }
        cell.addView(timeView)
        val middleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val nameView = TextView(this).apply {
            this.text = AdzanScheduler.PRAYER_NAMES[index]
            textSize = 15f
            setRighteous(bold = true)
            setTextColor(getColor(R.color.arrumy_text))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        middleRow.addView(nameView)
        val toggle = ToggleView(this).apply {
            isOn = Prefs.isEnabled(this@MainActivity, index)
            onToggle = { checked ->
                Prefs.setEnabled(this@MainActivity, index, checked)
                AdzanScheduler.scheduleAll(this@MainActivity)
                refreshPrayerList()
                Toast.makeText(
                    this@MainActivity,
                    "Adzan ${AdzanScheduler.PRAYER_NAMES[index]} ${if (checked) "diaktifkan" else "dimatikan"}",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
        middleRow.addView(toggle)
        cell.addView(middleRow)
        val voiceView = TextView(this).apply {
            textSize = 9f
            setRighteous()
            setTextColor(getColor(R.color.arrumy_text_soft))
            setPadding(0, dp(2), 0, 0)
        }
        cell.addView(voiceView)
        rowCards.add(cell)
        rowNameViews.add(nameView)
        rowTimeViews.add(timeView)
        rowVoiceViews.add(voiceView)
        rowToggles.add(toggle)
        return cell
    }

    /** Sel ke-6 grid: box Syuruq + Dhuha (dua baris + pembatas rambut). */
    private fun buildSyuruqCell(): LinearLayout {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = getDrawable(R.drawable.card_bg)
            elevation = dp(2).toFloat()
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        syuruqTimeView = TextView(this).apply {
            textSize = 15f
            setMonoBold()
            setTextColor(getColor(R.color.arrumy_emerald))
        }
        dhuhaTimeView = TextView(this).apply {
            textSize = 15f
            setMonoBold()
            setTextColor(getColor(R.color.arrumy_emerald))
        }
        cell.addView(syuruqRow("Syuruq", syuruqTimeView))
        cell.addView(dividerView())
        cell.addView(syuruqRow("Dhuha", dhuhaTimeView))
        return cell
    }

    /** Satu baris Syuruq/Dhuha: nama (kiri) + waktu mono (kanan). */
    private fun syuruqRow(name: String, timeView: TextView): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
            )
            addView(TextView(this@MainActivity).apply {
                this.text = name
                textSize = 15f
                setRighteous(bold = true)
                setTextColor(getColor(R.color.arrumy_text))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(timeView)
        }
    }

    /** Satu segmen baris izin: label + status (✓/!). Mengembalikan
     * TextView status supaya refreshPermissionViews bisa memperbaruinya. */
    private fun addPermSegment(
        parent: LinearLayout,
        label: String,
        onClick: () -> Unit,
    ): TextView {
        lateinit var statusView: TextView
        val segment = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            isClickable = true
            setOnClickListener { onClick() }
        }
        segment.addView(TextView(this).apply {
            this.text = label
            textSize = 11f
            setRighteous(bold = true)
            setTextColor(getColor(R.color.arrumy_text))
        })
        statusView = TextView(this).apply {
            textSize = 11f
            setRighteous(bold = true)
            setTextColor(getColor(R.color.arrumy_ok))
            setPadding(dp(4), 0, 0, 0)
        }
        segment.addView(statusView)
        parent.addView(segment)
        return statusView
    }

    /** Pembatas vertikal antar-segmen baris izin. */
    private fun permDivider(): View = View(this).apply {
        setBackgroundColor(getColor(R.color.arrumy_line))
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(16)).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    /** Pembatas tipis horizontal (antar-baris Syuruq/Dhuha). */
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
        val emerald = getColor(R.color.arrumy_emerald)
        val textColor = getColor(R.color.arrumy_text)
        val soft = getColor(R.color.arrumy_text_soft)
        val whiteSoft = getColor(R.color.arrumy_white_soft)
        val white = Color.WHITE
        for (i in 0..4) {
            rowTimeViews[i].text = today.times[i].format(timeFmt)
            val voiceNumber = VoiceStore.voiceNumberFor(i, today.dayOfYear)
            val voice = VoiceStore.voiceByNumber(voiceNumber)
            rowVoiceViews[i].text = voice.display
            // Sorot kartu sholat berikutnya: DIISI gradien zamrud (bukan
            // cuma garis) + teks putih. Tanpa pil "BERIKUTNYA" — kartu
            // terisi + hero + titik emas di busur sudah menandainya
            // (sesuai mockup referensi).
            val isNext = next != null && next.index == i
            rowCards[i].background = getDrawable(
                if (isNext) R.drawable.card_bg_next else R.drawable.card_bg,
            )
            rowNameViews[i].setTextColor(if (isNext) white else textColor)
            rowVoiceViews[i].setTextColor(if (isNext) whiteSoft else soft)
            rowTimeViews[i].setTextColor(if (isNext) white else emerald)
            rowToggles[i].filled = isNext
            rowToggles[i].isOn = Prefs.isEnabled(this, i)
        }
        syuruqTimeView.text = today.sunrise.format(timeFmt)
        dhuhaTimeView.text = today.dhuha.format(timeFmt)
        dayArcView.nextIndex = next?.index ?: -1
    }

    private fun updateNextPrayer() {
        val next = AdzanScheduler.nextPrayer(this)
        if (next == null) {
            nextNameView.text = "Semua adzan hari ini sudah lewat"
            nextDotView.visibility = View.GONE
            nextTimeView.text = ""
            countdownView.text = ""
            nextVoiceView.text = ""
            dayArcView.nextIndex = -1
            lastNextIndex = -1
            refreshAlarmStatus()
            return
        }
        nextDotView.visibility = View.VISIBLE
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
        dayArcView.nextIndex = next.index
        // Gerak halus: kartu hero memudar masuk saat sholat berikutnya berganti.
        if (next.index != lastNextIndex) {
            lastNextIndex = next.index
            heroCard.alpha = 0.4f
            heroCard.animate().alpha(1f).setDuration(400).start()
            refreshPrayerList()
            refreshAlarmStatus()
        }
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
        alarmStatusView.text = if (canExact) "✓" else "!"
        alarmStatusView.setTextColor(if (canExact) okColor else warnColor)

        // Optimasi baterai.
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        batteryStatusView.text = if (ignoring) "✓" else "!"
        batteryStatusView.setTextColor(if (ignoring) okColor else warnColor)

        // Notifikasi (Android 13+).
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        notifStatusView.text = if (notifOk) "✓" else "!"
        notifStatusView.setTextColor(if (notifOk) okColor else warnColor)
    }

    /** Penanda status alarm (v1.5.7): tampilkan sholat berikutnya +
     * apakah alarmnya benar-benar terpasang di AlarmManager. Bila
     * alarm hilang (mis. sesudah update / dibersihkan sistem), pasang
     * ulang sekarang juga + beri tahu pengguna. */
    private fun refreshAlarmStatus() {
        val next = AdzanScheduler.nextPrayer(this)
        if (next == null) {
            alarmNextView.text = "Semua adzan hari ini sudah lewat"
            alarmNextView.setTextColor(getColor(R.color.arrumy_text_soft))
            return
        }
        val name = AdzanScheduler.PRAYER_NAMES[next.index]
        val time = next.time.format(timeFmt)
        if (AdzanScheduler.isAlarmScheduled(this, next.index)) {
            alarmNextView.text = "Alarm aktif: $name $time ✓"
            alarmNextView.setTextColor(getColor(R.color.arrumy_ok))
        } else {
            // Coba pasang ulang sekarang juga, lalu periksa lagi —
            // label harus mencerminkan keadaan sesudah percobaan.
            AdzanScheduler.scheduleAll(this)
            if (AdzanScheduler.isAlarmScheduled(this, next.index)) {
                alarmNextView.text = "Alarm aktif: $name $time ✓"
                alarmNextView.setTextColor(getColor(R.color.arrumy_ok))
            } else {
                alarmNextView.text = "Alarm TIDAK TERJADWAL — $name $time !"
                alarmNextView.setTextColor(getColor(R.color.arrumy_warn))
            }
        }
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

    /**
     * Busur hari di hero: garis sinus tipis + 5 titik (Subuh..Isya).
     * Sholat berikutnya = titik emas + cincin glow; sisanya putih.
     * Mengikuti mockup: lebar busur = lebar hero - 2x28dp, amplitudo 14dp,
     * tinggi view 36dp (ruang untuk cincin supaya tidak terpotong).
     */
    private class DayArcView(context: Context) : View(context) {
        var nextIndex: Int = -1
            set(value) {
                field = value
                invalidate()
            }

        private val density = resources.displayMetrics.density
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 110
            strokeWidth = 2f * density
            style = Paint.Style.STROKE
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.arrumy_gold_soft)
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.arrumy_gold_soft)
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (36 * density).toInt())
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val x0 = 28f * density
            val x1 = w - 28f * density
            val amp = 14f * density
            val baseY = h - 8f * density
            val path = Path()
            for (i in 0..48) {
                val t = i / 48f
                val x = x0 + (x1 - x0) * t
                val y = baseY - amp * Math.sin(Math.PI * t).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, linePaint)
            for (i in 0..4) {
                val t = i / 4f
                val x = x0 + (x1 - x0) * t
                val y = baseY - amp * Math.sin(Math.PI * t).toFloat()
                if (i == nextIndex) {
                    canvas.drawCircle(x, y, 8f * density, ringPaint)
                    canvas.drawCircle(x, y, 5f * density, goldPaint)
                } else {
                    canvas.drawCircle(x, y, 4f * density, dotPaint)
                }
            }
        }
    }

    /**
     * Toggle on/off 36x22dp sesuai mockup (Switch bawaan terlalu besar).
     * Warna: aktif di kartu putih = track zamrud terang + knob putih;
     * aktif di kartu terisi = track putih + knob zamrud; mati = track
     * abu-abu (kartu putih) / putih transparan (kartu terisi).
     */
    private class ToggleView(context: Context) : View(context) {
        var isOn: Boolean = false
            set(value) {
                field = value
                invalidate()
            }
        var filled: Boolean = false
            set(value) {
                field = value
                invalidate()
            }
        var onToggle: ((Boolean) -> Unit)? = null

        private val density = resources.displayMetrics.density

        init {
            isClickable = true
            isFocusable = true
            setOnClickListener {
                isOn = !isOn
                onToggle?.invoke(isOn)
            }
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension((36 * density).toInt(), (22 * density).toInt())
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            when {
                isOn && filled -> {
                    trackPaint.color = Color.WHITE
                    knobPaint.color = context.getColor(R.color.arrumy_emerald)
                }
                isOn -> {
                    trackPaint.color = context.getColor(R.color.arrumy_emerald_bright)
                    knobPaint.color = Color.WHITE
                }
                filled -> {
                    trackPaint.color = Color.argb(102, 255, 255, 255)
                    knobPaint.color = Color.WHITE
                }
                else -> {
                    trackPaint.color = Color.parseColor("#C8D8CF")
                    knobPaint.color = Color.WHITE
                }
            }
            canvas.drawRoundRect(0f, 0f, w, h, h / 2f, h / 2f, trackPaint)
            val r = h / 2f - 2f * density
            val cx = if (isOn) w - h / 2f else h / 2f
            canvas.drawCircle(cx, h / 2f, r, knobPaint)
        }
    }
}
