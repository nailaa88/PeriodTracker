package com.example.periodtracker

import android.app.DatePickerDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

class PantauActivity : AppCompatActivity() {

    private val allLogs = mutableListOf<DiaryEntry>()
    private lateinit var adapter: PantauAdapter
    private var searchQuery = ""

    private val displayFmt = SimpleDateFormat("d MMMM yyyy", Locale("id", "ID"))
    private val shortFmt = SimpleDateFormat("d MMM", Locale("id", "ID"))
    private val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pantau)

        val prefs = getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val db = FirebaseFirestore.getInstance()

        findViewById<ImageView>(R.id.btnBackPantau).setOnClickListener { finish() }

        // 1. Sinkronisasi Data Siklus, Ibadah & Haid Berikutnya dari Kalender
        syncWithCalendarData(prefs, uid, db)

        // 2. Setup RecyclerView CRUD
        val rv = findViewById<RecyclerView>(R.id.rvPantauCatatan)
        adapter = PantauAdapter(
            list = emptyList(),
            onDetailClick = { entry -> showDetailBottomSheet(entry) },
            onEditClick = { entry -> showFormBottomSheet(entry) },
            onDeleteClick = { entry -> confirmDeleteDialog(entry) }
        )
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        // Muat data lokal terlebih dahulu agar langsung tampil instan
        loadLogsFromLocal(prefs)

        // 3. Tombol + Catat (BottomSheet Modern)
        findViewById<Button>(R.id.btnPantauTambahCatatan).setOnClickListener {
            showFormBottomSheet(null)
        }

        // 4. SearchView Pencarian
        findViewById<SearchView>(R.id.searchPantauCatatan).setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                searchQuery = query.orEmpty()
                filterLogs()
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                searchQuery = newText.orEmpty()
                filterLogs()
                return true
            }
        })

        // 5. Bagian TUBUHKU (BottomSheet Desain Baru untuk Suhu & Berat Badan)
        val tvSuhu = findViewById<TextView>(R.id.tvPantauSuhu)
        val tvBerat = findViewById<TextView>(R.id.tvPantauBerat)
        tvSuhu.text = prefs.getString("suhu_terakhir", "Belum tercatat")
        tvBerat.text = prefs.getString("berat_terakhir", "Belum tercatat")

        findViewById<Button>(R.id.btnCatatSuhu).setOnClickListener {
            showSingleMetricBottomSheet(
                emoji = "🌡️",
                title = "Catat Suhu Tubuh Pagi Hari",
                subtitle = "Ukur segera setelah bangun tidur sebelum beraktivitas",
                hint = "36.5",
                unit = "°C",
                accentColor = ContextCompat.getColor(this, R.color.primary_berry),
                currentVal = prefs.getString("suhu_terakhir", "")?.replace(" °C", "") ?: ""
            ) { rawVal ->
                val num = rawVal.toDoubleOrNull()
                if (num == null || num < 34.0 || num > 43.0) {
                    Toast.makeText(this, "Masukkan suhu tubuh valid (34.0 - 43.0 °C)", Toast.LENGTH_SHORT).show()
                    false
                } else {
                    val formatted = "$rawVal °C"
                    prefs.edit().putString("suhu_terakhir", formatted).apply()
                    tvSuhu.text = formatted
                    if (uid != null) {
                        db.collection("users").document(uid)
                            .set(hashMapOf("suhuTerakhir" to formatted), SetOptions.merge())
                    }
                    Toast.makeText(this, "Suhu tubuh $formatted tersimpan ✓", Toast.LENGTH_SHORT).show()
                    true
                }
            }
        }

        findViewById<Button>(R.id.btnCatatBerat).setOnClickListener {
            showSingleMetricBottomSheet(
                emoji = "⚖️",
                title = "Catat Berat Badan",
                subtitle = "Timbang di pagi hari agar perubahan siklus terlihat akurat",
                hint = "52.0",
                unit = "kg",
                accentColor = ContextCompat.getColor(this, R.color.dark_plum),
                currentVal = prefs.getString("berat_terakhir", "")?.replace(" kg", "") ?: ""
            ) { rawVal ->
                val num = rawVal.toDoubleOrNull()
                if (num == null || num < 20.0 || num > 250.0) {
                    Toast.makeText(this, "Masukkan berat badan valid (20 - 250 kg)", Toast.LENGTH_SHORT).show()
                    false
                } else {
                    val formatted = "$rawVal kg"
                    prefs.edit().putString("berat_terakhir", formatted).apply()
                    tvBerat.text = formatted
                    if (uid != null) {
                        db.collection("users").document(uid)
                            .set(hashMapOf("beratTerakhir" to formatted), SetOptions.merge())
                    }
                    Toast.makeText(this, "Berat badan $formatted tersimpan ✓", Toast.LENGTH_SHORT).show()
                    true
                }
            }
        }

        // 6. Bagian IBADAHKU (Mazhab & Utang Puasa Ramadan)
        val tvMazhabLabel = findViewById<TextView>(R.id.tvPantauMazhabLabel)
        val tvSisaPuasa = findViewById<TextView>(R.id.tvSisaUtangPuasa)

        fun refreshIbadahUI() {
            val mazhab = prefs.getString("namaMazhab", "Syafi'i") ?: "Syafi'i"
            val maxH = prefs.getInt("maksHaidMazhab", 15)
            val minS = prefs.getInt("minSuciMazhab", 15)
            tvMazhabLabel.text = "Mengikuti mazhab $mazhab (Haid maks $maxH hr, Suci min $minS hr)"

            val totalPuasa = prefs.getInt("utang_puasa_total", 5)
            val sisaPuasa = prefs.getInt("utang_puasa_sisa", 3)
            tvSisaPuasa.text = if (sisaPuasa <= 0) {
                "Alhamdulillah, seluruh utang puasa sudah lunas! ✓"
            } else {
                "Sisa $sisaPuasa hari lagi dari $totalPuasa hari"
            }
        }
        refreshIbadahUI()

        findViewById<TextView>(R.id.btnPantauGantiMazhab).setOnClickListener {
            showGantiMazhabBottomSheet(prefs) {
                refreshIbadahUI()
                syncWithCalendarData(prefs, uid, db)
            }
        }

        findViewById<TextView>(R.id.btnAturTotalPuasa).setOnClickListener {
            showSingleMetricBottomSheet(
                emoji = "🌙",
                title = "Atur Total Utang Puasa",
                subtitle = "Masukkan jumlah hari puasa Ramadan yang perlu diganti",
                hint = "6",
                unit = "hari",
                accentColor = Color.parseColor("#EF6C00"),
                currentVal = prefs.getInt("utang_puasa_total", 5).toString(),
                isDecimal = false
            ) { rawVal ->
                val total = rawVal.toIntOrNull()
                if (total == null || total < 0 || total > 60) {
                    Toast.makeText(this, "Masukkan jumlah hari antara 0 - 60", Toast.LENGTH_SHORT).show()
                    false
                } else {
                    prefs.edit()
                        .putInt("utang_puasa_total", total)
                        .putInt("utang_puasa_sisa", total)
                        .apply()
                    refreshIbadahUI()
                    Toast.makeText(this, "Total utang puasa diatur menjadi $total hari ✓", Toast.LENGTH_SHORT).show()
                    true
                }
            }
        }

        findViewById<Button>(R.id.btnPuasaGantiHariIni).setOnClickListener {
            val sisa = prefs.getInt("utang_puasa_sisa", 3)
            if (sisa > 0) {
                val baru = sisa - 1
                prefs.edit().putInt("utang_puasa_sisa", baru).apply()
                refreshIbadahUI()
                Toast.makeText(this, "Alhamdulillah! Utang puasa berkurang 1 hari 🌙", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Utang puasamu sudah lunas!", Toast.LENGTH_SHORT).show()
            }
        }

        // Sinkronkan juga dari Firestore di latar belakang
        loadLogsFromFirestore(prefs)
    }

    // SIMPAN & MUAT DAFTAR CATATAN KE PENYIMPANAN LOKAL (OFFLINE-FIRST)
    private fun saveLogsToLocal(prefs: android.content.SharedPreferences) {
        val arr = JSONArray()
        for (item in allLogs) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("userId", item.userId)
                put("tanggal", item.tanggal)
                put("aliran", item.aliran)
                put("gejala", item.gejala)
                put("mood", item.mood)
                put("catatan", item.catatan)
            }
            arr.put(obj)
        }
        prefs.edit().putString("pantau_diary_logs_json", arr.toString()).apply()
    }

    private fun loadLogsFromLocal(prefs: android.content.SharedPreferences) {
        val raw = prefs.getString("pantau_diary_logs_json", null) ?: return
        try {
            val arr = JSONArray(raw)
            allLogs.clear()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                allLogs.add(
                    DiaryEntry(
                        id = obj.optString("id"),
                        userId = obj.optString("userId"),
                        tanggal = obj.optString("tanggal"),
                        aliran = obj.optString("aliran"),
                        gejala = obj.optString("gejala"),
                        mood = obj.optString("mood"),
                        catatan = obj.optString("catatan")
                    )
                )
            }
            filterLogs()
        } catch (_: Exception) {
        }
    }

    // SINKRONISASI DENGAN KALENDER (Siklus, Ibadah, Haid Berikutnya)
    private fun syncWithCalendarData(
        prefs: android.content.SharedPreferences,
        uid: String?,
        db: FirebaseFirestore
    ) {
        fun applyCycleCalculation(panjangSiklus: Int, lamaHaid: Int, markedSet: Set<String>) {
            val today = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val todayStr = isoFmt.format(today.time)
            val sortedDates = markedSet.sorted()
            var lastStartCal: Calendar? = null

            if (sortedDates.isNotEmpty()) {
                var groupStart = sortedDates.first()
                var prevDate = sortedDates.first()
                for (i in 1 until sortedDates.size) {
                    val curr = sortedDates[i]
                    val dPrev = isoFmt.parse(prevDate)?.time ?: 0L
                    val dCurr = isoFmt.parse(curr)?.time ?: 0L
                    val diffDays = ((dCurr - dPrev) / (1000 * 60 * 60 * 24)).toInt()
                    if (diffDays > 2) {
                        groupStart = curr
                    }
                    prevDate = curr
                }
                isoFmt.parse(groupStart)?.let { parsed ->
                    lastStartCal = Calendar.getInstance().apply { time = parsed }
                }
            }

            val isPeriodToday = markedSet.contains(todayStr)
            val maxHaidMazhab = prefs.getInt("maksHaidMazhab", 15)
            val namaMazhab = prefs.getString("namaMazhab", "Syafi'i") ?: "Syafi'i"

            val nextPeriodCal = (lastStartCal?.clone() as? Calendar ?: today.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, panjangSiklus)
            }

            val tvStatusSiklus = findViewById<TextView>(R.id.tvPantauStatusSiklus)
            val tvStatusIbadah = findViewById<TextView>(R.id.tvPantauStatusIbadah)
            val tvHaidBerikut = findViewById<TextView>(R.id.tvPantauHaidBerikutnya)
            val tvRingkasanSiklus = findViewById<TextView>(R.id.tvPantauRingkasanSiklus)
            val tvJudulSuci = findViewById<TextView>(R.id.tvPantauJudulSuci)
            val tvKetSuci = findViewById<TextView>(R.id.tvPantauKetSuci)

            tvHaidBerikut.text = shortFmt.format(nextPeriodCal.time)
            tvRingkasanSiklus.text = "Siklusmu stabil (tiap $panjangSiklus hari, berlangsung $lamaHaid hari)"

            if (isPeriodToday) {
                var hariKe = 1
                if (lastStartCal != null) {
                    val diff = ((today.timeInMillis - lastStartCal!!.timeInMillis) / (1000 * 60 * 60 * 24)).toInt() + 1
                    if (diff >= 1) hariKe = diff
                }
                tvStatusSiklus.text = "Haid Hr-$hariKe"
                tvStatusSiklus.setTextColor(ContextCompat.getColor(this, R.color.primary_berry))

                if (hariKe <= maxHaidMazhab) {
                    tvStatusIbadah.text = "Sedang Haid"
                    tvStatusIbadah.setTextColor(ContextCompat.getColor(this, R.color.primary_berry))
                    tvJudulSuci.text = "🩸 Sedang dalam masa haid (Hari ke-$hariKe)"
                    tvJudulSuci.setTextColor(ContextCompat.getColor(this, R.color.primary_berry))
                    tvKetSuci.text = "Menurut mazhab $namaMazhab (maks $maxHaidMazhab hari), salat dan puasa belum diwajibkan. Puasa Ramadan wajib diganti di hari lain."
                } else {
                    tvStatusIbadah.text = "Istihadhah"
                    tvStatusIbadah.setTextColor(Color.parseColor("#EF6C00"))
                    tvJudulSuci.text = "⚠️ Melewati batas $maxHaidMazhab hari (Istihadhah)"
                    tvKetSuci.text = "Menurut mazhab $namaMazhab, darah setelah hari ke-$maxHaidMazhab terhitung istihadhah. Bersihkan diri, berwudu setiap waktu salat, dan tetap wajib salat."
                }
            } else {
                tvStatusSiklus.text = "Teratur"
                tvStatusSiklus.setTextColor(ContextCompat.getColor(this, R.color.primary_berry))
                tvStatusIbadah.text = "Suci"
                tvStatusIbadah.setTextColor(Color.parseColor("#2E7D32"))
                tvJudulSuci.text = "🕌 Kamu sedang suci"
                tvJudulSuci.setTextColor(Color.parseColor("#2E7D32"))
                tvKetSuci.text = "Kamu boleh salat dan puasa. Perkiraan haid berikutnya pada ${shortFmt.format(nextPeriodCal.time)}."
            }
        }

        val localSiklus = prefs.getInt("panjangSiklus", 26)
        val localHaid = prefs.getInt("lamaHaid", 5)
        val localMarked = prefs.getStringSet("markedPeriodDates", emptySet()) ?: emptySet()
        applyCycleCalculation(localSiklus, localHaid, localMarked)

        if (uid != null) {
            db.collection("users").document(uid).get().addOnSuccessListener { doc ->
                val siklusDb = (doc.getLong("panjangSiklus") ?: localSiklus.toLong()).toInt()
                val haidDb = (doc.getLong("lamaHaid") ?: localHaid.toLong()).toInt()
                val listDb = (doc.get("markedPeriodDates") as? List<*>)?.mapNotNull { it?.toString() }?.toSet() ?: localMarked
                applyCycleCalculation(siklusDb, haidDb, listDb)
            }
        }
    }

    // READ: Muat data catatan haid dari Firestore dan gabungkan dengan lokal
    private fun loadLogsFromFirestore(prefs: android.content.SharedPreferences) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val progress = findViewById<ProgressBar>(R.id.progressPantau)
        if (uid == null) {
            progress.visibility = View.GONE
            filterLogs()
            return
        }

        progress.visibility = View.VISIBLE
        FirebaseFirestore.getInstance().collection("period_logs")
            .whereEqualTo("userId", uid)
            .get()
            .addOnSuccessListener { snap ->
                progress.visibility = View.GONE
                if (!snap.isEmpty) {
                    val remoteLogs = mutableListOf<DiaryEntry>()
                    for (doc in snap.documents) {
                        val entry = DiaryEntry(
                            id = doc.getString("id") ?: doc.id,
                            userId = doc.getString("userId") ?: uid,
                            tanggal = doc.getString("tanggal") ?: "",
                            aliran = doc.getString("aliran") ?: "",
                            gejala = doc.getString("gejala") ?: "",
                            mood = doc.getString("mood") ?: "",
                            catatan = doc.getString("catatan") ?: ""
                        )
                        remoteLogs.add(entry)
                    }
                    // Gabungkan catatan lokal yang mungkin belum terkirim ke Firestore
                    val remoteIds = remoteLogs.map { it.id }.toSet()
                    val unsyncedLocal = allLogs.filter { it.id !in remoteIds }
                    allLogs.clear()
                    allLogs.addAll(unsyncedLocal)
                    allLogs.addAll(remoteLogs.reversed())
                    saveLogsToLocal(prefs)
                }
                filterLogs()
            }
            .addOnFailureListener {
                progress.visibility = View.GONE
                filterLogs()
            }
    }

    private fun filterLogs() {
        val tvEmpty = findViewById<TextView>(R.id.tvEmptyPantau)
        val q = searchQuery.trim()
        val hasil = if (q.isEmpty()) {
            allLogs.toList()
        } else {
            allLogs.filter {
                it.tanggal.contains(q, true) ||
                        it.aliran.contains(q, true) ||
                        it.gejala.contains(q, true) ||
                        it.mood.contains(q, true) ||
                        it.catatan.contains(q, true)
            }
        }
        adapter.updateData(hasil)
        if (hasil.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            tvEmpty.text = if (allLogs.isEmpty()) {
                "Belum ada catatan haid. Ketuk '+ Catat' untuk menambah!"
            } else {
                "Catatan tidak ditemukan untuk kata kunci \"$q\"."
            }
        } else {
            tvEmpty.visibility = View.GONE
        }
    }

    // DETAIL: BottomSheet Detail Catatan
    private fun showDetailBottomSheet(entry: DiaryEntry) {
        val dialog = BottomSheetDialog(this)
        val root = createBottomSheetContainer()

        val title = TextView(this).apply {
            text = "📋 Detail Catatan Siklus"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_main))
        }

        val cardInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFF5F7"))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 28 }
        }

        val infoText = TextView(this).apply {
            text = """
                📅 Tanggal: ${entry.tanggal}
                🩸 Aliran Darah: ${entry.aliran}
                🩺 Keluhan: ${entry.gejala}
                😊 Suasana Hati: ${entry.mood}
                
                📝 Catatan Tambahan:
                ${if (entry.catatan.isBlank()) "Tidak ada catatan" else entry.catatan}
            """.trimIndent()
            textSize = 14f
            setLineSpacing(8f, 1.1f)
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_main))
        }
        cardInfo.addView(infoText)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 32 }
        }

        val btnEdit = Button(this).apply {
            text = "✏️ Edit Catatan"
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            backgroundTintList = ContextCompat.getColorStateList(this@PantauActivity, R.color.primary_berry)
            layoutParams = LinearLayout.LayoutParams(0, 120, 1f).apply { marginEnd = 12 }
            setOnClickListener {
                dialog.dismiss()
                showFormBottomSheet(entry)
            }
        }

        val btnHapus = Button(this).apply {
            text = "🗑️ Hapus"
            setTextColor(Color.parseColor("#C62828"))
            setTypeface(null, Typeface.BOLD)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FFEBEE"))
            layoutParams = LinearLayout.LayoutParams(0, 120, 1f).apply { marginStart = 12 }
            setOnClickListener {
                dialog.dismiss()
                confirmDeleteDialog(entry)
            }
        }

        btnRow.addView(btnEdit)
        btnRow.addView(btnHapus)

        root.addView(title)
        root.addView(cardInfo)
        root.addView(btnRow)
        dialog.setContentView(root)
        dialog.show()
    }

    // CREATE & UPDATE: BottomSheet Form + Catat yang Menarik
    private fun showFormBottomSheet(existing: DiaryEntry?) {
        val dialog = BottomSheetDialog(this)
        val scroll = ScrollView(this)
        val root = createBottomSheetContainer()

        val title = TextView(this).apply {
            text = if (existing == null) "🌸 Catat Siklus & Keluhan" else "✏️ Edit Catatan Siklus"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_main))
        }

        val subtitle = TextView(this).apply {
            text = "Lengkapi kondisi harianmu agar prediksi siklus makin akurat"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_muted))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6 }
        }

        // Field 1: Tanggal
        val lblTgl = createFieldLabel("📅 Tanggal Catatan")
        val cal = Calendar.getInstance()
        val etTanggal = createStyledInput(existing?.tanggal ?: displayFmt.format(cal.time), "Pilih tanggal").apply {
            isFocusable = false
            setOnClickListener {
                DatePickerDialog(this@PantauActivity, { _, y, m, d ->
                    cal.set(y, m, d)
                    setText(displayFmt.format(cal.time))
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
            }
        }

        // Field 2: Pil Pilihan Aliran Haid
        val lblAliran = createFieldLabel("🩸 Aliran Darah")
        val aliranOptions = listOf("Haid Ringan", "Haid Sedang", "Haid Deras", "Flek", "Tidak Haid")
        var selectedAliran = existing?.aliran?.takeIf { aliranOptions.contains(it) } ?: "Haid Ringan"

        val hScrollAliran = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }
        val rowAliran = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val pillViews = mutableListOf<TextView>()

        fun updateAliranPills() {
            pillViews.forEach { tv ->
                val isSel = tv.text.toString() == selectedAliran
                tv.setBackgroundResource(if (isSel) R.drawable.bg_pill_selected else R.drawable.bg_pill_unselected)
                tv.setTextColor(
                    if (isSel) Color.WHITE
                    else ContextCompat.getColor(this@PantauActivity, R.color.text_main)
                )
                tv.setTypeface(null, if (isSel) Typeface.BOLD else Typeface.NORMAL)
            }
        }

        aliranOptions.forEach { opt ->
            val tvPill = TextView(this).apply {
                text = opt
                textSize = 12f
                setPadding(32, 18, 32, 18)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 14 }
                setOnClickListener {
                    selectedAliran = opt
                    updateAliranPills()
                }
            }
            pillViews.add(tvPill)
            rowAliran.addView(tvPill)
        }
        updateAliranPills()
        hScrollAliran.addView(rowAliran)

        // Field 3: Keluhan
        val lblGejala = createFieldLabel("🩺 Keluhan Fisik")
        val etGejala = createStyledInput(existing?.gejala ?: "", "Contoh: Kram perut, sakit kepala, pegal")

        // Field 4: Suasana Hati
        val lblMood = createFieldLabel("😊 Suasana Hati (Mood)")
        val etMood = createStyledInput(existing?.mood ?: "", "Contoh: Tenang, sensitif, mudah lelah")

        // Field 5: Catatan Tambahan
        val lblCatatan = createFieldLabel("📝 Catatan Tambahan")
        val etCatatan = createStyledInput(existing?.catatan ?: "", "Tulis catatan harianmu di sini...")

        // Tombol Simpan
        val btnSimpan = Button(this).apply {
            text = if (existing == null) "Simpan Catatan Siklus" else "Perbarui Catatan"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            backgroundTintList = ContextCompat.getColorStateList(this@PantauActivity, R.color.primary_berry)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                130
            ).apply { topMargin = 36 }
        }

        btnSimpan.setOnClickListener {
            val prefs = getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "local_user"
            val col = FirebaseFirestore.getInstance().collection("period_logs")
            val docId = existing?.id?.takeIf { it.isNotEmpty() } ?: UUID.randomUUID().toString()

            val entry = DiaryEntry(
                id = docId,
                userId = uid,
                tanggal = etTanggal.text.toString().trim(),
                aliran = selectedAliran,
                gejala = etGejala.text.toString().trim().ifEmpty { "Tidak ada keluhan" },
                mood = etMood.text.toString().trim().ifEmpty { "Tenang" },
                catatan = etCatatan.text.toString().trim()
            )

            // 1. Langsung perbarui daftar lokal & tampilan RecyclerView (0 detik, tanpa nunggu jaringan)
            val existingIndex = allLogs.indexOfFirst { it.id == docId }
            if (existingIndex >= 0) {
                allLogs[existingIndex] = entry
            } else {
                allLogs.add(0, entry)
            }
            saveLogsToLocal(prefs)

            // Kosongkan pencarian jika sebelumnya sedang memfilter agar item baru langsung terlihat
            val searchView = findViewById<SearchView>(R.id.searchPantauCatatan)
            if (searchQuery.isNotEmpty()) {
                searchQuery = ""
                searchView.setQuery("", false)
            }
            filterLogs()

            Toast.makeText(this, "Catatan berhasil disimpan ✓", Toast.LENGTH_SHORT).show()
            dialog.dismiss()

            // 2. Sinkronkan ke Firestore di latar belakang jika akun login & internet aktif
            if (FirebaseAuth.getInstance().currentUser != null) {
                col.document(docId).set(entry)
            }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(lblTgl)
        root.addView(etTanggal)
        root.addView(lblAliran)
        root.addView(hScrollAliran)
        root.addView(lblGejala)
        root.addView(etGejala)
        root.addView(lblMood)
        root.addView(etMood)
        root.addView(lblCatatan)
        root.addView(etCatatan)
        root.addView(btnSimpan)

        scroll.addView(root)
        dialog.setContentView(scroll)
        dialog.show()
    }

    // BOTTOM SHEET DESAIN MODERN UNTUK CATAT SUHU, CATAT BERAT, & UBAH TOTAL PUASA
    private fun showSingleMetricBottomSheet(
        emoji: String,
        title: String,
        subtitle: String,
        hint: String,
        unit: String,
        accentColor: Int,
        currentVal: String,
        isDecimal: Boolean = true,
        onSave: (String) -> Boolean
    ) {
        val dialog = BottomSheetDialog(this)
        val root = createBottomSheetContainer()

        val tvEmoji = TextView(this).apply {
            text = emoji
            textSize = 36f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(140, 140).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFF5F7"))
                shape = GradientDrawable.OVAL
            }
        }

        val tvTitle = TextView(this).apply {
            text = title
            textSize = 18f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_main))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 20 }
        }

        val tvSub = TextView(this).apply {
            text = subtitle
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_muted))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6 }
        }

        val inputBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(32, 16, 32, 16)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FAF6F8"))
                cornerRadius = 36f
                setStroke(3, accentColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 28 }
        }

        val etValue = EditText(this).apply {
            setText(currentVal)
            this.hint = hint
            textSize = 26f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentColor)
            background = null
            inputType = if (isDecimal) {
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            } else {
                InputType.TYPE_CLASS_NUMBER
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvUnit = TextView(this).apply {
            text = unit
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_muted))
        }

        inputBox.addView(etValue)
        inputBox.addView(tvUnit)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 32 }
        }

        val btnBatal = Button(this).apply {
            text = "Batal"
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_muted))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#F3EFF1"))
            layoutParams = LinearLayout.LayoutParams(0, 120, 1f).apply { marginEnd = 12 }
            setOnClickListener { dialog.dismiss() }
        }

        val btnSimpan = Button(this).apply {
            text = "Simpan"
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            backgroundTintList = android.content.res.ColorStateList.valueOf(accentColor)
            layoutParams = LinearLayout.LayoutParams(0, 120, 1f).apply { marginStart = 12 }
            setOnClickListener {
                val raw = etValue.text.toString().trim()
                if (onSave(raw)) {
                    dialog.dismiss()
                }
            }
        }

        btnRow.addView(btnBatal)
        btnRow.addView(btnSimpan)

        root.addView(tvEmoji)
        root.addView(tvTitle)
        root.addView(tvSub)
        root.addView(inputBox)
        root.addView(btnRow)

        dialog.setContentView(root)
        dialog.show()
    }

    // BOTTOM SHEET DESAIN MODERN UNTUK GANTI MAZHAB
    private fun showGantiMazhabBottomSheet(
        prefs: android.content.SharedPreferences,
        onMazhabChanged: () -> Unit
    ) {
        val dialog = BottomSheetDialog(this)
        val root = createBottomSheetContainer()

        val tvEmoji = TextView(this).apply {
            text = "🕌"
            textSize = 34f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(132, 132).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E3F2FD"))
                shape = GradientDrawable.OVAL
            }
        }

        val tvTitle = TextView(this).apply {
            text = "Pilih Mazhab Fikih"
            textSize = 19f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_main))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 16 }
        }

        val tvSub = TextView(this).apply {
            text = "Perhitungan batas maksimal haid dan minimal suci akan otomatis menyesuaikan"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_muted))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6
                bottomMargin = 24
            }
        }

        root.addView(tvEmoji)
        root.addView(tvTitle)
        root.addView(tvSub)

        data class MazhabOption(val nama: String, val maxHaid: Int, val minSuci: Int, val ket: String)

        val daftarMazhab = listOf(
            MazhabOption("Syafi'i", 15, 15, "Haid maks 15 hari • Masa suci min 15 hari (Umum di Indonesia)"),
            MazhabOption("Hanafi", 10, 15, "Haid maks 10 hari • Masa suci min 15 hari"),
            MazhabOption("Maliki", 15, 15, "Haid maks 15 hari • Masa suci min 15 hari"),
            MazhabOption("Hambali", 15, 13, "Haid maks 15 hari • Masa suci min 13 hari")
        )

        val currentMazhab = prefs.getString("namaMazhab", "Syafi'i") ?: "Syafi'i"

        daftarMazhab.forEach { item ->
            val isSelected = item.nama.equals(currentMazhab, ignoreCase = true)

            val cardOption = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(34, 28, 34, 28)
                background = GradientDrawable().apply {
                    setColor(if (isSelected) Color.parseColor("#FFF0F5") else Color.parseColor("#FAF6F8"))
                    cornerRadius = 32f
                    setStroke(
                        if (isSelected) 4 else 2,
                        if (isSelected) ContextCompat.getColor(this@PantauActivity, R.color.primary_berry)
                        else Color.parseColor("#E6DCE0")
                    )
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 16 }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvNama = TextView(this).apply {
                text = "Mazhab ${item.nama}"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(
                    if (isSelected) ContextCompat.getColor(this@PantauActivity, R.color.primary_berry)
                    else ContextCompat.getColor(this@PantauActivity, R.color.text_main)
                )
            }

            val tvDetail = TextView(this).apply {
                text = item.ket
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_muted))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 4 }
            }

            textCol.addView(tvNama)
            textCol.addView(tvDetail)

            val badgeStatus = TextView(this).apply {
                text = if (isSelected) "✓ Aktif" else "Pilih"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setPadding(24, 12, 24, 12)
                setTextColor(if (isSelected) Color.WHITE else ContextCompat.getColor(this@PantauActivity, R.color.dark_plum))
                background = GradientDrawable().apply {
                    setColor(
                        if (isSelected) ContextCompat.getColor(this@PantauActivity, R.color.primary_berry)
                        else Color.parseColor("#F3E5F5")
                    )
                    cornerRadius = 40f
                }
            }

            cardOption.addView(textCol)
            cardOption.addView(badgeStatus)

            cardOption.setOnClickListener {
                prefs.edit()
                    .putString("namaMazhab", item.nama)
                    .putInt("maksHaidMazhab", item.maxHaid)
                    .putInt("minSuciMazhab", item.minSuci)
                    .apply()

                val uid = FirebaseAuth.getInstance().currentUser?.uid
                if (uid != null) {
                    FirebaseFirestore.getInstance().collection("users").document(uid)
                        .set(
                            hashMapOf(
                                "namaMazhab" to item.nama,
                                "maksHaidMazhab" to item.maxHaid,
                                "minSuciMazhab" to item.minSuci
                            ),
                            SetOptions.merge()
                        )
                }

                onMazhabChanged()
                Toast.makeText(this, "Mazhab diganti ke ${item.nama} ✓", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }

            root.addView(cardOption)
        }

        dialog.setContentView(root)
        dialog.show()
    }

    private fun createBottomSheetContainer(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 28, 48, 48)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadii = floatArrayOf(56f, 56f, 56f, 56f, 0f, 0f, 0f, 0f)
            }
            val handle = View(this@PantauActivity).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E0D6DA"))
                    cornerRadius = 12f
                }
                layoutParams = LinearLayout.LayoutParams(100, 10).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = 28
                }
            }
            addView(handle)
        }
    }

    private fun createFieldLabel(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_main))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 24 }
        }
    }

    private fun createStyledInput(initialText: String, hintText: String): EditText {
        return EditText(this).apply {
            setText(initialText)
            hint = hintText
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@PantauActivity, R.color.text_main))
            setBackgroundResource(R.drawable.bg_pill_unselected)
            setPadding(36, 26, 36, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }
    }

    // DELETE: Dialog Konfirmasi Hapus
    private fun confirmDeleteDialog(entry: DiaryEntry) {
        AlertDialog.Builder(this)
            .setTitle("Hapus Catatan?")
            .setMessage("Yakin ingin menghapus catatan tanggal ${entry.tanggal}?")
            .setPositiveButton("Hapus") { _, _ ->
                val prefs = getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
                allLogs.removeAll { it.id == entry.id }
                saveLogsToLocal(prefs)
                filterLogs()
                Toast.makeText(this, "Catatan dihapus 🗑️", Toast.LENGTH_SHORT).show()

                if (entry.id.isNotEmpty() && FirebaseAuth.getInstance().currentUser != null) {
                    FirebaseFirestore.getInstance().collection("period_logs").document(entry.id).delete()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}