package com.example.periodtracker

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class HomeFragment : Fragment() {
    private var gelasAir = 0
    private val targetAir = 8
    private var panjangSiklus = 26
    private var lamaHaid = 10
    private val markedPeriodDates = mutableSetOf<String>()
    private val selectedSymptomsToday = mutableSetOf<String>()

    private val todayCal: Calendar = Calendar.getInstance()
    private val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val headerDateFormat = SimpleDateFormat("EEEE, d MMMM", Locale("id", "ID"))
    private val shortDateFormat = SimpleDateFormat("d MMM", Locale("id", "ID"))
    private val fullDisplayFormat = SimpleDateFormat("d MMMM yyyy", Locale("id", "ID"))

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_home, container, false)

        val tvHeaderTanggal = view.findViewById<TextView>(R.id.tvHeaderTanggal)
        val tvSapaanNama = view.findViewById<TextView>(R.id.tvSapaanNama)
        val tvAirMinum = view.findViewById<TextView>(R.id.tvAirMinumCount)
        val btnTambahAir = view.findViewById<Button>(R.id.btnTambahAir)
        val btnMulaiHaid = view.findViewById<Button>(R.id.btnMulaiHaid)
        val btnSudahSiap = view.findViewById<Button>(R.id.btnSudahSiap)

        val todayKey = keyFormat.format(todayCal.time)
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)

        // Muat data tanggal haid & siklus tersimpan secara lokal terlebih dahulu
        muatSiklusDariPrefs(prefs)

        tvHeaderTanggal.text = headerDateFormat.format(todayCal.time).replaceFirstChar { it.uppercase() }
        renderStripMingguan(view)

        val namaLokal = prefs.getString("user_display_name", prefs.getString("namaPanggilan", "fira")) ?: "fira"
        tvSapaanNama.text = "Halo, $namaLokal"

        gelasAir = prefs.getInt("water_$todayKey", 0)
        tvAirMinum.text = "$gelasAir/$targetAir gelas"
        renderWaterDots(view, gelasAir)
        updateTampilanSiklusBeranda(view)

        val isSiapToday = prefs.getBoolean("pad_ready_$todayKey", false)
        btnSudahSiap.text = if (isSiapToday) "Tersimpan ✓" else "Sudah siap"
        btnSudahSiap.isEnabled = !isSiapToday

        val localSavedSymptoms = prefs.getStringSet("symptoms_$todayKey", emptySet()) ?: emptySet()
        selectedSymptomsToday.clear()
        selectedSymptomsToday.addAll(localSavedSymptoms)
        renderOnlySelectedSymptoms(view)

        loadUserDataFromFirestore(view)

        // Ikon Lonceng Notifikasi -> Membuka Pusat Pemberitahuan Sinkron dengan Profil
        view.findViewById<ImageView>(R.id.ivNotificationBell).setOnClickListener {
            showBerandaNotificationCenter(prefs)
        }

        btnMulaiHaid.setOnClickListener {
            val currentTodayKey = keyFormat.format(todayCal.time)
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (markedPeriodDates.contains(currentTodayKey)) {
                markedPeriodDates.remove(currentTodayKey)
                Toast.makeText(requireContext(), "Haid hari ini ditandai selesai ✓", Toast.LENGTH_SHORT).show()
            } else {
                markedPeriodDates.add(currentTodayKey)
                Toast.makeText(requireContext(), "Haid hari ini tercatat & tersinkron ke Kalender 🌸", Toast.LENGTH_SHORT).show()
            }
            prefs.edit().putStringSet("markedPeriodDates", markedPeriodDates.toSet()).apply()
            if (uid != null) {
                val sorted = markedPeriodDates.sorted()
                FirebaseFirestore.getInstance().collection("users").document(uid)
                    .set(
                        hashMapOf(
                            "markedPeriodDates" to sorted,
                            "lamaHaid" to getLastCycleDuration()
                        ),
                        SetOptions.merge()
                    )
            }
            updateTampilanSiklusBeranda(view)
            renderStripMingguan(view)
        }

        btnTambahAir.setOnClickListener {
            val currentTodayKey = keyFormat.format(todayCal.time)
            if (gelasAir < targetAir) {
                gelasAir++
                tvAirMinum.text = "$gelasAir/$targetAir gelas"
                renderWaterDots(view, gelasAir)
                simpanAirMinumKeFirestore(currentTodayKey, gelasAir)
                if (gelasAir == targetAir) {
                    Toast.makeText(requireContext(), "Target 8 gelas air minum hari ini tercapai! 💧", Toast.LENGTH_SHORT).show()
                }
            } else {
                gelasAir = 0
                tvAirMinum.text = "$gelasAir/$targetAir gelas"
                renderWaterDots(view, gelasAir)
                simpanAirMinumKeFirestore(currentTodayKey, gelasAir)
            }
        }

        btnSudahSiap.setOnClickListener {
            val currentTodayKey = keyFormat.format(todayCal.time)
            btnSudahSiap.text = "Tersimpan ✓"
            btnSudahSiap.isEnabled = false
            prefs.edit().putBoolean("pad_ready_$currentTodayKey", true).apply()
            FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
                FirebaseFirestore.getInstance().collection("users").document(uid)
                    .collection("daily_logs").document(currentTodayKey)
                    .set(hashMapOf("padReady" to true), SetOptions.merge())
            }
            Toast.makeText(requireContext(), "Perlengkapan haid hari ini sudah siap! ✓", Toast.LENGTH_SHORT).show()
        }

        view.findViewById<TextView>(R.id.btnCatatLebihBanyak).setOnClickListener {
            startActivity(Intent(requireContext(), SymptomsActivity::class.java))
        }

        return view
    }

    override fun onResume() {
        super.onResume()
        todayCal.time = Calendar.getInstance().time
        val todayKey = keyFormat.format(todayCal.time)
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)

        muatSiklusDariPrefs(prefs)

        val localSavedSymptoms = prefs.getStringSet("symptoms_$todayKey", emptySet()) ?: emptySet()
        selectedSymptomsToday.clear()
        selectedSymptomsToday.addAll(localSavedSymptoms)

        // Sinkronkan juga jika baru menambah gejala dari SymptomsActivity (+ Catat lebih banyak)
        if (selectedSymptomsToday.isNotEmpty()) {
            sinkronGejalaKePantau(
                prefs = prefs,
                todayKey = todayKey,
                todayDisplay = fullDisplayFormat.format(todayCal.time),
                gejalaList = selectedSymptomsToday.toList()
            )
        }

        val namaLokal = prefs.getString("user_display_name", prefs.getString("namaPanggilan", "fira")) ?: "fira"
        view?.let {
            it.findViewById<TextView>(R.id.tvSapaanNama).text = "Halo, $namaLokal"
            it.findViewById<TextView>(R.id.tvHeaderTanggal).text =
                headerDateFormat.format(todayCal.time).replaceFirstChar { c -> c.uppercase() }
            renderOnlySelectedSymptoms(it)
            renderWaterDots(it, gelasAir)
            renderStripMingguan(it)
            updateTampilanSiklusBeranda(it)
            loadUserDataFromFirestore(it)
        }
    }

    private fun muatSiklusDariPrefs(prefs: android.content.SharedPreferences) {
        panjangSiklus = prefs.getInt("panjangSiklus", 26)
        lamaHaid = prefs.getInt("lamaHaid", 10)
        val savedDates = prefs.getStringSet("markedPeriodDates", null)
        if (savedDates != null) {
            markedPeriodDates.clear()
            markedPeriodDates.addAll(savedDates)
        }
    }

    // 8 TITIK PROGRES AIR MINUM
    private fun renderWaterDots(rootView: View, filledCount: Int) {
        val dotBox = rootView.findViewById<LinearLayout?>(R.id.layoutDotAirMinum) ?: return
        dotBox.removeAllViews()
        for (i in 1..targetAir) {
            val dot = View(requireContext()).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(
                        if (i <= filledCount) Color.parseColor("#5C6BC0")
                        else Color.parseColor("#D1C4E9")
                    )
                }
                layoutParams = LinearLayout.LayoutParams(22, 22).apply {
                    marginEnd = 10
                }
            }
            dotBox.addView(dot)
        }
    }

    // GRAFIK BATANG 6 SIKLUS TERAKHIR OTOMATIS MENGIKUTI DATA HAID NYATA
    private fun renderSixCycleBars(rootView: View, currentCycle: Int) {
        val barBox = rootView.findViewById<LinearLayout?>(R.id.layoutBar6Siklus) ?: return
        barBox.removeAllViews()

        // 1. Kelompokkan tanggal haid berurutan menjadi daftar periode siklus
        val sortedDates = markedPeriodDates.sorted()
        val cycleStarts = mutableListOf<Calendar>()
        val periodLengths = mutableListOf<Int>()
        var i = 0
        while (i < sortedDates.size) {
            val startCal = Calendar.getInstance().apply {
                time = keyFormat.parse(sortedDates[i]) ?: todayCal.time
            }
            var dur = 1
            while (i + 1 < sortedDates.size) {
                val curr = keyFormat.parse(sortedDates[i]) ?: break
                val next = keyFormat.parse(sortedDates[i + 1]) ?: break
                val diff = ((next.time - curr.time) / (1000 * 60 * 60 * 24)).toInt()
                if (diff == 1) {
                    dur++
                    i++
                } else break
            }
            cycleStarts.add(startCal)
            periodLengths.add(dur)
            i++
        }

        // 2. Hitung jarak siklus antarbulan dari tanggal haid yang tercatat (mendukung telat hingga 90 hari)
        val realCycleGaps = mutableListOf<Int>()
        for (j in 1 until cycleStarts.size) {
            val gap = ((resetTime(cycleStarts[j]).timeInMillis - resetTime(cycleStarts[j - 1]).timeInMillis) / (1000 * 60 * 60 * 24)).toInt()
            if (gap in 15..90) realCycleGaps.add(gap)
        }

        // 3. Perbarui rata-rata siklus & rata-rata haid secara otomatis
        val avgSiklus = if (realCycleGaps.isNotEmpty()) realCycleGaps.average().toInt() else currentCycle
        val avgHaid = if (periodLengths.isNotEmpty()) periodLengths.average().toInt() else lamaHaid
        panjangSiklus = avgSiklus
        lamaHaid = avgHaid
        rootView.findViewById<TextView?>(R.id.tvAnalisisSiklus)?.text = "$avgSiklus hari"
        rootView.findViewById<TextView?>(R.id.tvAnalisisHaid)?.text = "$avgHaid hari"

        // 4. Susun 6 siklus terakhir (data riwayat nyata di kanan, baseline di kiri jika belum 6 bulan)
        val history = if (realCycleGaps.size >= 6) {
            realCycleGaps.takeLast(6)
        } else {
            val padCount = 6 - realCycleGaps.size
            val defaults = listOf(28, 25, 30, 27, 29, currentCycle).take(padCount)
            defaults + realCycleGaps
        }

        val maxCycle = history.maxOrNull()?.toFloat() ?: 32f
        history.forEachIndexed { idx, days ->
            val isLatest = idx == history.lastIndex
            val col = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    setMargins(6, 0, 6, 0)
                }
            }
            val barHeight = (((days - 18).coerceAtLeast(4) / (maxCycle - 18f).coerceAtLeast(10f)) * 135)
                .toInt()
                .coerceIn(32, 145)
            val bar = View(requireContext()).apply {
                background = GradientDrawable().apply {
                    cornerRadius = 18f
                    setColor(
                        if (isLatest) Color.parseColor("#C2185B")
                        else Color.parseColor("#E6C2D1")
                    )
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, barHeight)
            }
            col.addView(bar)
            barBox.addView(col)
        }
    }

    // PUSAT NOTIFIKASI BERANDA: POP-UP ELEGAN DI TENGAH LAYAR
    private fun showBerandaNotificationCenter(prefs: android.content.SharedPreferences) {
        val dialog = android.app.Dialog(requireContext())
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val outerWrapper = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
        }
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 44, 48, 44)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFFDFE"))
                cornerRadius = 56f
            }
        }

        // Header Judul & Tombol Tutup (✕) di Pojok Kanan Atas
        val headerRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tvTitle = TextView(requireContext()).apply {
            text = "Pengingat Hari Ini"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2B1B24"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnClose = TextView(requireContext()).apply {
            text = "✕"
            textSize = 15f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#8A727E"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5EEF1"))
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(68, 68)
            setOnClickListener { dialog.dismiss() }
        }
        headerRow.addView(tvTitle)
        headerRow.addView(btnClose)
        container.addView(headerRow)

        val mode = prefs.getString("notif_sound_mode", "popup") ?: "popup"
        val jamTenang = prefs.getBoolean("sw_jam_tenang", true)
        val modeText = when (mode) {
            "alarm" -> "Alarm berbunyi & getar"
            "popup" -> "Pesan masuk (seperti SMS)"
            else -> "Mode senyap"
        }
        val tvSubMode = TextView(requireContext()).apply {
            text = "$modeText  •  Jam tenang ${if (jamTenang) "aktif" else "nonaktif"}"
            textSize = 12.5f
            setTextColor(Color.parseColor("#8A727E"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6; bottomMargin = 24 }
        }
        container.addView(tvSubMode)

        // Daftar Pengingat Aktif
        val activeNotifs = mutableListOf<Pair<String, String>>()
        if (prefs.getBoolean("sw_bawa_pembalut", true)) {
            activeNotifs.add("Siapkan pembalut cadangan" to "Pengingat pagi sebelum beraktivitas")
        }
        if (prefs.getBoolean("sw_persiapan_haid", true)) {
            activeNotifs.add("Persiapan siklus (H-3)" to "Pemberitahuan 3 hari menjelang perkiraan haid")
        }
        if (prefs.getBoolean("sw_air_minum", true)) {
            activeNotifs.add("Hidrasi tubuh ($gelasAir/$targetAir gelas)" to "Minum air putih secara berkala setiap 2 jam")
        }
        if (prefs.getBoolean("sw_istirahat", true)) {
            activeNotifs.add("Waktu istirahat malam" to "Tidur teratur pukul 21.30 menjaga ritme hormon")
        }
        if (prefs.getBoolean("sw_masa_subur", true)) {
            activeNotifs.add("Pantauan masa subur" to "Info otomatis saat memasuki jendela ovulasi")
        }

        if (activeNotifs.isEmpty()) {
            val tvEmpty = TextView(requireContext()).apply {
                text = "Tidak ada pengingat aktif. Kamu dapat menyalakannya kembali di menu Profil."
                textSize = 13f
                setTextColor(Color.parseColor("#8A727E"))
                setPadding(0, 20, 0, 20)
            }
            container.addView(tvEmpty)
        } else {
            activeNotifs.forEachIndexed { index, (judul, ket) ->
                val row = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(4, 18, 4, 18)
                }
                val dot = View(requireContext()).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#D81B60"))
                    }
                    layoutParams = LinearLayout.LayoutParams(16, 16).apply {
                        marginEnd = 24
                    }
                }
                val textCol = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvJ = TextView(requireContext()).apply {
                    text = judul
                    textSize = 14.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor("#2B1B24"))
                }
                val tvK = TextView(requireContext()).apply {
                    text = ket
                    textSize = 12f
                    setTextColor(Color.parseColor("#8A727E"))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 3 }
                }
                textCol.addView(tvJ)
                textCol.addView(tvK)
                row.addView(dot)
                row.addView(textCol)
                container.addView(row)

                if (index < activeNotifs.lastIndex) {
                    val divider = View(requireContext()).apply {
                        setBackgroundColor(Color.parseColor("#F3ECEF"))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            2
                        ).apply { marginStart = 40 }
                    }
                    container.addView(divider)
                }
            }
        }

        // Tombol Pil Uji Bunyi & Notifikasi di Bagian Bawah Kartu
        val btnTes = TextView(requireContext()).apply {
            text = "Uji Bunyi & Notifikasi"
            textSize = 13.5f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#AD1457"))
            setPadding(0, 26, 0, 26)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FCE4EC"))
                cornerRadius = 100f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 28 }
            setOnClickListener {
                ReminderActivity.sendSmartReminderNotification(
                    context = requireContext(),
                    prefs = prefs,
                    customTitle = "Pengingat Siklus Hari Ini",
                    customBody = "Jangan lupa siapkan pembalut & penuhi target 8 gelas air minum."
                )
            }
        }
        container.addView(btnTes)
        outerWrapper.addView(container)

        dialog.setContentView(outerWrapper)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setGravity(Gravity.CENTER)
        }
        dialog.show()
    }

    // Hanya menampilkan gejala yang DIPILIH + tombol "+ Catat lebih banyak"
    private fun renderOnlySelectedSymptoms(rootView: View) {
        val defaultPills = listOf(
            R.id.pillGejala1,
            R.id.pillGejala2,
            R.id.pillGejala3,
            R.id.pillGejala4,
            R.id.pillGejala5
        )
        defaultPills.forEach { pillId ->
            val pillView = rootView.findViewById<TextView>(pillId)
            pillView.visibility = View.GONE
            (pillView.parent as? LinearLayout)?.let { rowParent ->
                if (rowParent.findViewById<View>(R.id.btnCatatLebihBanyak) == null) {
                    rowParent.visibility = View.GONE
                }
            }
        }

        val btnCatatLebih = rootView.findViewById<TextView>(R.id.btnCatatLebihBanyak)
        val lastRow = btnCatatLebih.parent as? LinearLayout ?: return
        val cardContent = lastRow.parent as? LinearLayout ?: return

        cardContent.findViewWithTag<LinearLayout>("dynamic_symptoms_box")?.let {
            cardContent.removeView(it)
        }

        val chosenList = selectedSymptomsToday.toList()
        if (chosenList.isNotEmpty()) {
            val dynamicBox = LinearLayout(requireContext()).apply {
                tag = "dynamic_symptoms_box"
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            chosenList.chunked(2).forEach { pair ->
                val row = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 20 }
                }
                pair.forEach { symptomName ->
                    val pill = TextView(requireContext()).apply {
                        text = "$symptomName  ✕"
                        textSize = 13f
                        setBackgroundResource(R.drawable.bg_pill_selected)
                        setTextColor(ContextCompat.getColor(requireContext(), R.color.card_white))
                        setTypeface(null, Typeface.BOLD)
                        setPadding(36, 20, 36, 20)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = 20 }
                    }
                    pill.setOnClickListener {
                        selectedSymptomsToday.remove(symptomName)
                        renderOnlySelectedSymptoms(rootView)
                        simpanGejalaHariIni()
                    }
                    row.addView(pill)
                }
                dynamicBox.addView(row)
            }
            val insertIndex = cardContent.indexOfChild(lastRow).coerceAtLeast(1)
            cardContent.addView(dynamicBox, insertIndex)
        }
    }

    private fun simpanGejalaHariIni() {
        val todayKey = keyFormat.format(todayCal.time)
        val todayDisplay = fullDisplayFormat.format(todayCal.time)
        val gejalaList = selectedSymptomsToday.toList()
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)

        prefs.edit()
            .putStringSet("symptoms_$todayKey", selectedSymptomsToday.toSet())
            .apply()

        // Sinkronkan otomatis ke daftar "Siklusku & Catatan Haid" di halaman Pantau
        sinkronGejalaKePantau(prefs, todayKey, todayDisplay, gejalaList)

        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid != null) {
            val db = FirebaseFirestore.getInstance()
            val data = hashMapOf<String, Any>(
                "tanggal" to todayKey,
                "gejalaHariIni" to gejalaList
            )
            db.collection("users").document(uid)
                .set(
                    hashMapOf(
                        "gejalaTerakhir" to gejalaList,
                        "tanggalGejalaTerakhir" to todayKey
                    ),
                    SetOptions.merge()
                )
            db.collection("users").document(uid)
                .collection("daily_symptoms").document(todayKey)
                .set(data, SetOptions.merge())
        }
        Toast.makeText(
            requireContext(),
            if (gejalaList.isEmpty()) "Gejala hari ini dikosongkan" else "Gejala diperbarui & tersinkron ke Pantau ✓",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun sinkronGejalaKePantau(
        prefs: android.content.SharedPreferences,
        todayKey: String,
        todayDisplay: String,
        gejalaList: List<String>
    ) {
        val raw = prefs.getString("pantau_diary_logs_json", "[]") ?: "[]"
        val arr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
        val newArr = JSONArray()
        val autoId = "beranda_symptoms_$todayKey"

        // Salin item lama selain entri otomatis hari ini
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.optString("id") != autoId) {
                newArr.put(obj)
            }
        }

        // Jika ada gejala dipilih, masukkan di urutan paling atas daftar Pantau
        if (gejalaList.isNotEmpty()) {
            val isHaid = markedPeriodDates.contains(todayKey)
            val entryObj = JSONObject().apply {
                put("id", autoId)
                put("userId", FirebaseAuth.getInstance().currentUser?.uid ?: "local_user")
                put("tanggal", todayDisplay)
                put("aliran", if (isHaid) "Haid Sedang" else "Tidak Haid")
                put("gejala", gejalaList.joinToString(", "))
                put("mood", if (gejalaList.contains("Mudah Marah")) "Sensitif" else "Tenang")
                put("catatan", "Dicatat dari Gejala Hari Ini di Beranda")
            }
            val finalArr = JSONArray()
            finalArr.put(entryObj)
            for (i in 0 until newArr.length()) {
                finalArr.put(newArr.getJSONObject(i))
            }
            prefs.edit().putString("pantau_diary_logs_json", finalArr.toString()).apply()
        } else {
            prefs.edit().putString("pantau_diary_logs_json", newArr.toString()).apply()
        }
    }

    private fun resetTime(cal: Calendar): Calendar {
        return (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    private fun renderStripMingguan(rootView: View) {
        val weekCal = (todayCal.clone() as Calendar).apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        val dayLabelIds = listOf(
            R.id.tvWeekDay1, R.id.tvWeekDay2, R.id.tvWeekDay3,
            R.id.tvWeekDay4, R.id.tvWeekDay5, R.id.tvWeekDay6, R.id.tvWeekDay7
        )
        val dayNumIds = listOf(
            R.id.tvWeekDate1, R.id.tvWeekDate2, R.id.tvWeekDate3,
            R.id.tvWeekDate4, R.id.tvWeekDate5, R.id.tvWeekDate6, R.id.tvWeekDate7
        )
        val namaHariSingkat = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
        val todayKey = keyFormat.format(todayCal.time)

        for (i in 0 until 7) {
            val cellKey = keyFormat.format(weekCal.time)
            val tvLabel = rootView.findViewById<TextView?>(dayLabelIds[i])
            val tvDate = rootView.findViewById<TextView?>(dayNumIds[i])

            tvLabel?.text = namaHariSingkat[i]
            tvDate?.text = weekCal.get(Calendar.DAY_OF_MONTH).toString()

            when {
                cellKey == todayKey -> {
                    tvDate?.setBackgroundResource(R.drawable.bg_pill_selected)
                    tvDate?.setTextColor(ContextCompat.getColor(requireContext(), R.color.card_white))
                    tvDate?.setTypeface(null, Typeface.BOLD)
                }
                markedPeriodDates.contains(cellKey) -> {
                    tvDate?.setBackgroundResource(R.drawable.bg_pill_unselected)
                    tvDate?.setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
                    tvDate?.setTypeface(null, Typeface.BOLD)
                }
                else -> {
                    tvDate?.background = null
                    tvDate?.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_main))
                    tvDate?.setTypeface(null, Typeface.NORMAL)
                }
            }
            weekCal.add(Calendar.DAY_OF_MONTH, 1)
        }
    }

    private fun loadUserDataFromFirestore(rootView: View) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val db = FirebaseFirestore.getInstance()
        val todayKey = keyFormat.format(todayCal.time)
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)

        gelasAir = prefs.getInt("water_$todayKey", 0)
        rootView.findViewById<TextView>(R.id.tvAirMinumCount).text = "$gelasAir/$targetAir gelas"
        renderWaterDots(rootView, gelasAir)

        val btnSudahSiap = rootView.findViewById<Button>(R.id.btnSudahSiap)
        val isSiapToday = prefs.getBoolean("pad_ready_$todayKey", false)
        btnSudahSiap.text = if (isSiapToday) "Tersimpan ✓" else "Sudah siap"
        btnSudahSiap.isEnabled = !isSiapToday

        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (!isAdded) return@addOnSuccessListener
                val nama = prefs.getString("user_display_name", doc.getString("namaPanggilan") ?: "") ?: ""
                if (nama.isNotEmpty()) {
                    rootView.findViewById<TextView>(R.id.tvSapaanNama).text = "Halo, $nama"
                }
                panjangSiklus = (doc.getLong("panjangSiklus") ?: 26L).toInt()
                lamaHaid = (doc.getLong("lamaHaid") ?: 10L).toInt()

                @Suppress("UNCHECKED_CAST")
                val savedDates = doc.get("markedPeriodDates") as? List<String>
                if (savedDates != null) {
                    markedPeriodDates.clear()
                    markedPeriodDates.addAll(savedDates)
                    prefs.edit().putStringSet("markedPeriodDates", markedPeriodDates.toSet()).apply()
                }
                updateTampilanSiklusBeranda(rootView)
                renderStripMingguan(rootView)
            }

        db.collection("users").document(uid).collection("daily_logs").document(todayKey).get()
            .addOnSuccessListener { logDoc ->
                if (!isAdded) return@addOnSuccessListener
                if (logDoc.exists()) {
                    val waterDb = (logDoc.getLong("airMinum") ?: gelasAir.toLong()).toInt()
                    val padReadyDb = logDoc.getBoolean("padReady") ?: isSiapToday
                    gelasAir = waterDb
                    prefs.edit()
                        .putInt("water_$todayKey", waterDb)
                        .putBoolean("pad_ready_$todayKey", padReadyDb)
                        .apply()
                    rootView.findViewById<TextView>(R.id.tvAirMinumCount).text = "$gelasAir/$targetAir gelas"
                    renderWaterDots(rootView, gelasAir)
                    btnSudahSiap.text = if (padReadyDb) "Tersimpan ✓" else "Sudah siap"
                    btnSudahSiap.isEnabled = !padReadyDb
                }
            }

        db.collection("users").document(uid).collection("daily_symptoms").document(todayKey).get()
            .addOnSuccessListener { symDoc ->
                if (!isAdded) return@addOnSuccessListener
                @Suppress("UNCHECKED_CAST")
                val gejalaDb = symDoc.get("gejalaHariIni") as? List<String>
                if (gejalaDb != null) {
                    selectedSymptomsToday.clear()
                    selectedSymptomsToday.addAll(gejalaDb)
                    prefs.edit().putStringSet("symptoms_$todayKey", selectedSymptomsToday.toSet()).apply()
                    renderOnlySelectedSymptoms(rootView)
                }
            }
    }

    private fun getLatestCycleStart(): Calendar {
        val sorted = markedPeriodDates.sorted()
        if (sorted.isEmpty()) return todayCal.clone() as Calendar
        var startKey = sorted.last()
        for (i in sorted.size - 1 downTo 1) {
            val curr = keyFormat.parse(sorted[i]) ?: break
            val prev = keyFormat.parse(sorted[i - 1]) ?: break
            val diff = ((curr.time - prev.time) / (1000 * 60 * 60 * 24)).toInt()
            if (diff == 1) startKey = sorted[i - 1] else break
        }
        return Calendar.getInstance().apply { time = keyFormat.parse(startKey) ?: todayCal.time }
    }

    private fun getLastCycleDuration(): Int {
        val lastStart = getLatestCycleStart()
        var count = 0
        val temp = lastStart.clone() as Calendar
        while (markedPeriodDates.contains(keyFormat.format(temp.time))) {
            count++
            temp.add(Calendar.DAY_OF_MONTH, 1)
        }
        return count.coerceAtLeast(lamaHaid)
    }

    private fun updateTampilanSiklusBeranda(rootView: View) {
        val todayKey = keyFormat.format(todayCal.time)
        val lastStart = getLatestCycleStart()
        val durasiAktual = getLastCycleDuration()

        val predStart = (lastStart.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, panjangSiklus)
        }
        val pengingatStart = (predStart.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -3)
        }
        val sisaHari = ((resetTime(predStart).timeInMillis - resetTime(todayCal).timeInMillis) / (1000 * 60 * 60 * 24)).toInt()

        val tvLabelAtasLingkaran = rootView.findViewById<TextView?>(R.id.tvRingTopLabel)
        val tvAngkaLingkaran = rootView.findViewById<TextView>(R.id.tvCountdownDays)
        val tvSubLingkaran = rootView.findViewById<TextView?>(R.id.tvRingBottomLabel)
        val tvHaidBerikutnya = rootView.findViewById<TextView>(R.id.tvNextPeriodDate)
        val tvSubSiklus = rootView.findViewById<TextView>(R.id.tvCycleDaySubtext)
        val btnMulaiHaid = rootView.findViewById<Button>(R.id.btnMulaiHaid)
        val tvFaseStatus = rootView.findViewById<TextView?>(R.id.tvPhaseStatusText)
        val tvTipsFase = rootView.findViewById<TextView?>(R.id.tvPhaseBannerTip)
        val tvPengingatSub = rootView.findViewById<TextView?>(R.id.tvCardReminderSub)

        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)

        // 1. Cek jika Mode Kehamilan aktif
        if (prefs.getBoolean("pregnancy_mode_enabled", false)) {
            val hphtMillis = prefs.getLong("hpht_millis", lastStart.timeInMillis)
            val diffDays = ((resetTime(todayCal).timeInMillis - hphtMillis) / (1000 * 60 * 60 * 24)).toInt().coerceAtLeast(0)
            val weeks = diffDays / 7
            val remDays = diffDays % 7
            val hplCal = Calendar.getInstance().apply {
                timeInMillis = hphtMillis
                add(Calendar.DAY_OF_YEAR, 280)
            }
            val hplText = SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).format(hplCal.time)
            val trimester = when {
                weeks < 13 -> "Trimester 1"
                weeks < 28 -> "Trimester 2"
                else -> "Trimester 3"
            }
            tvLabelAtasLingkaran?.text = "Usia Kehamilan"
            tvAngkaLingkaran.text = "$weeks"
            tvSubLingkaran?.text = "minggu $remDays hari"
            tvHaidBerikutnya.text = "Perkiraan lahir (HPL): $hplText"
            tvSubSiklus.text = "$trimester • Minggu ke-$weeks"
            tvFaseStatus?.text = "$trimester • Minggu ke-$weeks"
            tvTipsFase?.text = "Jaga nutrisi seimbang, asupan asam folat, hidrasi, dan rutin kontrol kehamilan."
            tvPengingatSub?.text = "Mode kehamilan aktif"
            btnMulaiHaid.visibility = View.GONE
            return
        }

        // Hitung & perbarui Analisis Siklus (Rata-rata siklus, rata-rata haid, & grafik 6 siklus)
        renderSixCycleBars(rootView, panjangSiklus)

        when {
            // 2. Sedang dalam masa haid hari ini
            markedPeriodDates.contains(todayKey) -> {
                var haidKe = 1
                val temp = todayCal.clone() as Calendar
                while (true) {
                    temp.add(Calendar.DAY_OF_MONTH, -1)
                    if (markedPeriodDates.contains(keyFormat.format(temp.time))) haidKe++ else break
                }
                btnMulaiHaid.visibility = View.VISIBLE
                tvLabelAtasLingkaran?.text = "Masa Haid"
                tvAngkaLingkaran.text = haidKe.toString()
                tvSubLingkaran?.text = "hari ke-$haidKe"
                tvHaidBerikutnya.text = "Haid berikutnya ${shortDateFormat.format(predStart.time)}"
                tvSubSiklus.text = "Masa Haid ke-$haidKe • perkiraan $durasiAktual hari"
                btnMulaiHaid.text = "Selesai Haid"
                tvFaseStatus?.text = "Masa Haid"
                tvTipsFase?.text = "Kamu sedang dalam masa haid hari ke-$haidKe. Perbanyak istirahat, kompres hangat, dan ganti pembalut tiap 4 jam."
                tvPengingatSub?.text = "Sedang masa haid"
            }

            // 3. Tepat di hari prediksi haid (Hari-H) namun belum dicatat
            sisaHari == 0 -> {
                btnMulaiHaid.visibility = View.VISIBLE
                tvLabelAtasLingkaran?.text = "Prediksi Haid"
                tvAngkaLingkaran.text = "Hari Ini"
                tvSubLingkaran?.text = "siap sedia"
                tvHaidBerikutnya.text = "Perkiraan mulai hari ini (${shortDateFormat.format(predStart.time)})"
                tvSubSiklus.text = "Siklus ke-$panjangSiklus hari • Belum dicatat"
                btnMulaiHaid.text = "Mulai Haid"
                tvFaseStatus?.text = "Prediksi Haid Hari Ini"
                tvTipsFase?.text = "Siklusmu diprediksi mulai hari ini. Siapkan pembalut dan ketuk 'Mulai Haid' jika sudah mulai."
                tvPengingatSub?.text = "Prediksi haid hari ini"
            }

            // 4. Terlambat haid (tanggal perkiraan sudah terlewat) + Notifikasi & saran medis bertingkat
            sisaHari < 0 -> {
                val telat = -sisaHari
                btnMulaiHaid.visibility = View.VISIBLE
                tvLabelAtasLingkaran?.text = "Terlambat haid"
                tvAngkaLingkaran.text = "$telat"
                tvSubLingkaran?.text = "hari"
                tvHaidBerikutnya.text = "Seharusnya mulai ${shortDateFormat.format(predStart.time)}"
                tvSubSiklus.text = "Terlambat $telat hari • siklus $panjangSiklus hari"
                btnMulaiHaid.text = "Mulai Haid"

                val (judulNotif, saranMedis) = when {
                    telat >= 30 -> "Telat Haid $telat Hari (≥ 1 Bulan)" to
                            "Segera periksakan diri ke dokter kandungan/obgyn untuk mengecek kondisi hormon atau siklus."
                    telat >= 14 -> "Telat Haid $telat Hari" to
                            "Disarankan melakukan tes kehamilan (testpack) mandiri, kurangi stres, dan jaga pola tidur."
                    else -> "Siklus Terlambat $telat Hari" to
                            "Siklus melewati perkiraan rata-rata. Tetap tenang, jaga hidrasi, dan istirahat cukup."
                }
                tvFaseStatus?.text = "Terlambat $telat hari"
                tvTipsFase?.text = saranMedis
                tvPengingatSub?.text = "Terlambat $telat hari"

                // Kirim notifikasi pengingat telat haid ke HP (maksimal 1x sehari)
                val lastLateNotif = prefs.getString("last_late_notif_date", "")
                if (lastLateNotif != todayKey) {
                    prefs.edit().putString("last_late_notif_date", todayKey).apply()
                    ReminderActivity.sendSmartReminderNotification(
                        context = requireContext(),
                        prefs = prefs,
                        customTitle = judulNotif,
                        customBody = saranMedis
                    )
                }
            }

            // 5. Masa suci / menjelang haid normal
            else -> {
                val lastPeriodKeyBefore = markedPeriodDates.filter { it < todayKey }.maxOrNull()
                val suciKe = if (lastPeriodKeyBefore != null) {
                    val lastPeriodDate = keyFormat.parse(lastPeriodKeyBefore)
                    if (lastPeriodDate != null) {
                        val lastPeriodCal = Calendar.getInstance().apply { time = lastPeriodDate }
                        ((resetTime(todayCal).timeInMillis - resetTime(lastPeriodCal).timeInMillis) / (1000 * 60 * 60 * 24)).toInt().coerceAtLeast(1)
                    } else 1
                } else 1
                btnMulaiHaid.visibility = View.VISIBLE
                tvLabelAtasLingkaran?.text = "Prediksi Haid dalam"
                tvAngkaLingkaran.text = sisaHari.toString()
                tvSubLingkaran?.text = "hari lagi"
                tvHaidBerikutnya.text = "Haid berikutnya ${shortDateFormat.format(predStart.time)}"
                tvSubSiklus.text = "Masa Suci ke-$suciKe • perkiraan $durasiAktual hari"
                btnMulaiHaid.text = "Mulai Haid"
                tvFaseStatus?.text = if (sisaHari <= 3) "Menjelang haid" else "Masa Suci ke-$suciKe"
                tvTipsFase?.text = "Pengingat siap pada ${shortDateFormat.format(pengingatStart.time)}, tiga hari sebelum haid. Haid berikutnya diperkirakan ${shortDateFormat.format(predStart.time)}."
                tvPengingatSub?.text = "Haid $sisaHari hari lagi"
            }
        }
    }

    private fun simpanAirMinumKeFirestore(dateKey: String, jumlah: Int) {
        requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putInt("water_$dateKey", jumlah)
            .apply()
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance().collection("users").document(uid)
            .collection("daily_logs").document(dateKey)
            .set(hashMapOf("airMinum" to jumlah), SetOptions.merge())
    }
}