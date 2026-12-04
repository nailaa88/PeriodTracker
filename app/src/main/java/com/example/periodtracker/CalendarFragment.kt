package com.example.periodtracker

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class CalendarFragment : Fragment() {
    private val todayCal: Calendar = Calendar.getInstance()
    private val displayedCal: Calendar = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
    }
    private val markedPeriodDates = mutableSetOf<String>()
    private var panjangSiklus = 26
    private var selectedDateKey = ""
    private var selectedDateLabel = ""
    private var selectedCal: Calendar = Calendar.getInstance()
    private var namaMazhab = "Syafi'i"
    private var maksHaidMazhab = 15
    private var minSuciMazhab = 15

    private lateinit var layoutDays: LinearLayout
    private lateinit var tvHeaderBulan: TextView
    private lateinit var tvGridMonth: TextView
    private lateinit var tvSelectedDate: TextView
    private lateinit var tvBadgeHariSiklus: TextView
    private lateinit var tvStatusHari: TextView
    private lateinit var tvSuhu: TextView
    private lateinit var tvBerat: TextView
    private lateinit var tvInfoTerakhirTubuh: TextView
    private lateinit var tvJadwalHaid: TextView
    private lateinit var tvJadwalPengingat: TextView
    private lateinit var tvJadwalPrediksi: TextView
    private lateinit var tvPrediksiHaidBerikutnya: TextView
    private lateinit var tvPrediksiSub: TextView
    private lateinit var progressSiklus: ProgressBar
    private lateinit var tvProgressSiklusText: TextView

    private val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val monthYearFormat = SimpleDateFormat("MMMM yyyy", Locale("id", "ID"))
    private val fullDateFormat = SimpleDateFormat("d MMM yyyy", Locale("id", "ID"))
    private val shortDateFormat = SimpleDateFormat("d MMM", Locale("id", "ID"))

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_calendar, container, false)
        layoutDays = view.findViewById(R.id.layoutCalendarDays)
        tvHeaderBulan = view.findViewById(R.id.tvHeaderBulanTahun)
        tvGridMonth = view.findViewById(R.id.tvGridMonthTitle)
        tvSelectedDate = view.findViewById(R.id.tvSelectedDate)
        tvBadgeHariSiklus = view.findViewById(R.id.tvBadgeHariSiklus)
        tvStatusHari = view.findViewById(R.id.tvStatusHariKalender)
        tvSuhu = view.findViewById(R.id.tvSuhuTercatat)
        tvBerat = view.findViewById(R.id.tvBeratTercatat)
        tvInfoTerakhirTubuh = view.findViewById(R.id.tvInfoTerakhirTubuh)
        tvJadwalHaid = view.findViewById(R.id.tvJadwalHaidRentang)
        tvJadwalPengingat = view.findViewById(R.id.tvJadwalPengingat)
        tvJadwalPrediksi = view.findViewById(R.id.tvJadwalPrediksiRentang)
        tvPrediksiHaidBerikutnya = view.findViewById(R.id.tvPrediksiHaidBerikutnya)
        tvPrediksiSub = view.findViewById(R.id.tvPrediksiSub)
        progressSiklus = view.findViewById(R.id.progressSiklusKalender)
        tvProgressSiklusText = view.findViewById(R.id.tvProgressSiklusText)

        selectedDateKey = keyFormat.format(todayCal.time)
        selectedDateLabel = fullDateFormat.format(todayCal.time)
        tvSelectedDate.text = selectedDateLabel
        simpanTanggalDipilihKePrefs(selectedDateKey)

        initDefaultPeriodDates()

        view.findViewById<Button>(R.id.btnCatatSuhuBerat).setOnClickListener {
            showCatatTubuhDialog()
        }
        view.findViewById<TextView>(R.id.btnPrevMonth).setOnClickListener {
            displayedCal.add(Calendar.MONTH, -1)
            renderCalendar()
        }
        view.findViewById<TextView>(R.id.btnNextMonth).setOnClickListener {
            displayedCal.add(Calendar.MONTH, 1)
            renderCalendar()
        }

        loadUserDataFromFirestore(view)
        updateInfoUntukTanggal(selectedCal)
        updateJadwalDanPrediksi()
        renderCalendar()
        return view
    }

    override fun onResume() {
        super.onResume()
        val now = Calendar.getInstance()
        todayCal.time = now.time
        view?.let { loadUserDataFromFirestore(it) }
    }

    private fun simpanTanggalDipilihKePrefs(dateKey: String) {
        requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putString("selectedCalendarDateKey", dateKey)
            .apply()
    }

    private fun initDefaultPeriodDates() {
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        val savedLocal = prefs.getStringSet("markedPeriodDates", null)
        if (savedLocal != null) {
            markedPeriodDates.clear()
            markedPeriodDates.addAll(savedLocal)
            return
        }
        val temp = todayCal.clone() as Calendar
        for (d in 11..20) {
            if (d <= temp.getActualMaximum(Calendar.DAY_OF_MONTH)) {
                temp.set(Calendar.DAY_OF_MONTH, d)
                markedPeriodDates.add(keyFormat.format(temp.time))
            }
        }
        simpanKeLocalPrefs()
    }

    private fun simpanKeLocalPrefs() {
        if (!isAdded) return
        requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("markedPeriodDates", markedPeriodDates.toSet())
            .putInt("panjangSiklus", panjangSiklus)
            .putInt("lamaHaid", getLastCycleDuration())
            .apply()
    }

    private fun loadUserDataFromFirestore(rootView: View) {
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        namaMazhab = prefs.getString("namaMazhab", "Syafi'i") ?: "Syafi'i"
        maksHaidMazhab = prefs.getInt("maksHaidMazhab", 15)
        minSuciMazhab = prefs.getInt("minSuciMazhab", 15)

        val suhuLokal = prefs.getString("suhu_terakhir", "") ?: ""
        val beratLokal = prefs.getString("berat_terakhir", "") ?: ""
        if (suhuLokal.isNotEmpty() && suhuLokal != "Belum tercatat") tvSuhu.text = suhuLokal
        if (beratLokal.isNotEmpty() && beratLokal != "Belum tercatat") tvBerat.text = beratLokal

        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance().collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (!isAdded) return@addOnSuccessListener
                panjangSiklus = (doc.getLong("panjangSiklus") ?: 26L).toInt()
                namaMazhab = doc.getString("namaMazhab") ?: namaMazhab
                maksHaidMazhab = (doc.getLong("maksHaidMazhab") ?: maksHaidMazhab.toLong()).toInt()
                minSuciMazhab = (doc.getLong("minSuciMazhab") ?: minSuciMazhab.toLong()).toInt()

                @Suppress("UNCHECKED_CAST")
                val savedDates = doc.get("markedPeriodDates") as? List<String>
                if (savedDates != null) {
                    markedPeriodDates.clear()
                    markedPeriodDates.addAll(savedDates)
                }

                // Sinkronkan juga ke SharedPreferences agar PantauActivity langsung terbaca akurat
                simpanKeLocalPrefs()

                val suhu = doc.getString("suhuBasalText") ?: ""
                val berat = doc.getString("beratBadanText") ?: ""
                val suhuPantau = doc.getString("suhuTerakhir") ?: ""
                val beratPantau = doc.getString("beratTerakhir") ?: ""
                val tanggalCatat = doc.getString("tanggalCatatTubuh") ?: ""

                rootView.findViewById<TextView>(R.id.tvBadgeSiklusKalender).text = "Siklus $panjangSiklus hari"
                if (suhuPantau.isNotEmpty()) {
                    tvSuhu.text = suhuPantau
                } else if (suhu.isNotEmpty()) {
                    tvSuhu.text = "$suhu °C"
                }

                if (beratPantau.isNotEmpty()) {
                    tvBerat.text = beratPantau
                } else if (berat.isNotEmpty()) {
                    tvBerat.text = "$berat kg"
                }

                if (tanggalCatat.isNotEmpty()) {
                    tvInfoTerakhirTubuh.text = "✓ Tersimpan pada $tanggalCatat"
                }

                updateInfoUntukTanggal(selectedCal)
                updateJadwalDanPrediksi()
                renderCalendar()
            }
    }

    private fun simpanTanggalHaidKeFirestore() {
        // 1. Simpan instan ke lokal agar PantauActivity langsung sinkron
        simpanKeLocalPrefs()

        // 2. Simpan ke Firestore
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val sortedDates = markedPeriodDates.sorted()
        val updates = hashMapOf<String, Any>(
            "markedPeriodDates" to sortedDates,
            "lamaHaid" to getLastCycleDuration(),
            "panjangSiklus" to panjangSiklus
        )
        FirebaseFirestore.getInstance().collection("users").document(uid)
            .set(updates, SetOptions.merge())
    }

    // Ketuk 1x tanggal di kalender -> langsung berubah pink (haid) atau batal haid!
    private fun toggleTanggalHaidLangsung(targetCal: Calendar) {
        val dateKey = keyFormat.format(targetCal.time)
        val dateLabel = fullDateFormat.format(targetCal.time)
        if (markedPeriodDates.contains(dateKey)) {
            markedPeriodDates.remove(dateKey)
            Toast.makeText(requireContext(), "Tanda haid $dateLabel dihapus", Toast.LENGTH_SHORT).show()
        } else {
            cekIstihadhahSebelumTambah(targetCal)
            markedPeriodDates.add(dateKey)
            cekDurasiMaksimalMazhab()
            Toast.makeText(requireContext(), "Tercatat haid: $dateLabel 🌸", Toast.LENGTH_SHORT).show()
        }
        simpanTanggalHaidKeFirestore()
        updateInfoUntukTanggal(targetCal)
        updateJadwalDanPrediksi()
        renderCalendar()
    }

    private fun cekIstihadhahSebelumTambah(newStartCal: Calendar) {
        val newKey = keyFormat.format(newStartCal.time)
        val prevDayCal = (newStartCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
        if (markedPeriodDates.contains(keyFormat.format(prevDayCal.time))) return
        val lastEndKey = markedPeriodDates.filter { it < newKey }.maxOrNull() ?: return
        val lastEndDate = keyFormat.parse(lastEndKey) ?: return
        val selisihMs = resetTime(newStartCal).timeInMillis - resetTime(Calendar.getInstance().apply { time = lastEndDate }).timeInMillis
        val hariSuci = (selisihMs / (1000 * 60 * 60 * 24)).toInt() - 1
        if (hariSuci in 1 until minSuciMazhab) {
            AlertDialog.Builder(requireContext())
                .setTitle("⚠️ Peringatan Istihadhah (Mazhab $namaMazhab)")
                .setMessage("Masa suci kamu baru $hariSuci hari (minimal suci Mazhab $namaMazhab adalah $minSuciMazhab hari).\n\n• Darah ini tergolong Istihadhah (tetap wajib shalat/puasa dengan berwudhu tiap masuk waktu shalat).\n• Saran: Segera periksa ke dokter kandungan atau bidan untuk memastikan kondisi kesehatanmu.")
                .setPositiveButton("Mengerti", null)
                .show()
        }
    }

    private fun cekDurasiMaksimalMazhab() {
        val durasiTerakhir = getLastCycleDuration()
        if (durasiTerakhir > maksHaidMazhab) {
            AlertDialog.Builder(requireContext())
                .setTitle("⚠️ Melebihi Batas $maksHaidMazhab Hari (Mazhab $namaMazhab)")
                .setMessage("Durasi darah berturut-turut mencapai $durasiTerakhir hari, melewati batas maksimal haid Mazhab $namaMazhab ($maksHaidMazhab hari). Hari selebihnya tergolong Istihadhah. Disarankan mandi wajib setelah hari ke-$maksHaidMazhab dan periksa ke dokter.")
                .setPositiveButton("Mengerti", null)
                .show()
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

    private fun getPhaseDayInfo(targetCal: Calendar): Pair<Boolean, Int> {
        val targetKey = keyFormat.format(targetCal.time)
        if (markedPeriodDates.contains(targetKey)) {
            var haidKe = 1
            val temp = targetCal.clone() as Calendar
            while (true) {
                temp.add(Calendar.DAY_OF_MONTH, -1)
                if (markedPeriodDates.contains(keyFormat.format(temp.time))) {
                    haidKe++
                } else {
                    break
                }
            }
            return Pair(true, haidKe)
        } else {
            val lastPeriodKeyBefore = markedPeriodDates.filter { it < targetKey }.maxOrNull()
            if (lastPeriodKeyBefore != null) {
                val lastPeriodDate = keyFormat.parse(lastPeriodKeyBefore)
                if (lastPeriodDate != null) {
                    val lastPeriodCal = Calendar.getInstance().apply { time = lastPeriodDate }
                    val diffDays = ((resetTime(targetCal).timeInMillis - resetTime(lastPeriodCal).timeInMillis) / (1000 * 60 * 60 * 24)).toInt()
                    return Pair(false, diffDays.coerceAtLeast(1))
                }
            }
            return Pair(false, 0)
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
            if (diff == 1) {
                startKey = sorted[i - 1]
            } else {
                break
            }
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
        return count.coerceAtLeast(5)
    }

    private fun getPredictedPeriodKeys(): Set<String> {
        val lastStart = getLatestCycleStart()
        val durasi = getLastCycleDuration()
        val predStart = (lastStart.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, panjangSiklus)
        }
        val set = mutableSetOf<String>()
        repeat(durasi) {
            set.add(keyFormat.format(predStart.time))
            predStart.add(Calendar.DAY_OF_MONTH, 1)
        }
        return set
    }

    private fun getReminderKeys(): Set<String> {
        val lastStart = getLatestCycleStart()
        val remStart = (lastStart.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, panjangSiklus - 3)
        }
        val set = mutableSetOf<String>()
        repeat(3) {
            set.add(keyFormat.format(remStart.time))
            remStart.add(Calendar.DAY_OF_MONTH, 1)
        }
        return set
    }

    private fun updateInfoUntukTanggal(targetCal: Calendar) {
        val targetKey = keyFormat.format(targetCal.time)
        val (isHaid, dayNumber) = getPhaseDayInfo(targetCal)
        val predKeys = getPredictedPeriodKeys()
        val remKeys = getReminderKeys()
        when {
            isHaid -> {
                tvBadgeHariSiklus.text = "Haid ke-$dayNumber"
                tvStatusHari.text = "🩸 Masa Haid hari ke-$dayNumber (batas maks $maksHaidMazhab hari) • Ketuk tanggal lagi untuk menghapus"
            }
            remKeys.contains(targetKey) -> {
                tvBadgeHariSiklus.text = "Suci ke-$dayNumber"
                tvStatusHari.text = "🔔 Pengingat Haid (Masa Suci ke-$dayNumber) • Ketuk tanggal jika sudah haid"
            }
            predKeys.contains(targetKey) -> {
                tvBadgeHariSiklus.text = "Suci ke-$dayNumber"
                tvStatusHari.text = "◌ Prediksi haid berikutnya (Suci ke-$dayNumber) • Ketuk tanggal jika sudah haid"
            }
            dayNumber > 0 -> {
                tvBadgeHariSiklus.text = "Suci ke-$dayNumber"
                val sisaMinSuci = minSuciMazhab - dayNumber
                if (sisaMinSuci > 0) {
                    tvStatusHari.text = "✨ Masa Suci ke-$dayNumber (kurang $sisaMinSuci hari lagi mencapai minimal suci $minSuciMazhab hari)"
                } else {
                    tvStatusHari.text = "✅ Masa Suci ke-$dayNumber (sudah memenuhi minimal suci $minSuciMazhab hari)"
                }
            }
            else -> {
                tvBadgeHariSiklus.text = "Belum dicatat"
                tvStatusHari.text = "Ketuk angka tanggal di kalender untuk menandai haid"
            }
        }
    }

    private fun updateJadwalDanPrediksi() {
        val lastStart = getLatestCycleStart()
        val durasi = getLastCycleDuration()
        val lastEnd = (lastStart.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, durasi - 1)
        }
        val predStart = (lastStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, panjangSiklus) }
        val predEnd = (predStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, durasi - 1) }
        val pengingatStart = (predStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -3) }
        val pengingatEnd = (predStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
        val sisaHari = ((resetTime(predStart).timeInMillis - resetTime(todayCal).timeInMillis) / (1000 * 60 * 60 * 24)).toInt()
        val (isHaidToday, dayNumToday) = getPhaseDayInfo(todayCal)

        if (markedPeriodDates.isEmpty()) {
            tvJadwalHaid.text = "Belum ditandai"
        } else {
            tvJadwalHaid.text = "${shortDateFormat.format(lastStart.time)} - ${shortDateFormat.format(lastEnd.time)} ($durasi hr)"
        }
        tvJadwalPengingat.text = "${shortDateFormat.format(pengingatStart.time)} - ${shortDateFormat.format(pengingatEnd.time)}"
        tvJadwalPrediksi.text = "${shortDateFormat.format(predStart.time)} - ${shortDateFormat.format(predEnd.time)} ($durasi hr)"
        tvPrediksiHaidBerikutnya.text = "Haid berikutnya ${shortDateFormat.format(predStart.time)}"
        tvPrediksiSub.text = if (sisaHari >= 0) {
            "Perkiraan durasi $durasi hari • $sisaHari hari lagi"
        } else {
            "Terlambat ${-sisaHari} hari dari jadwal prediksi"
        }
        if (isHaidToday) {
            progressSiklus.max = maksHaidMazhab
            progressSiklus.progress = dayNumToday.coerceIn(1, maksHaidMazhab)
            tvProgressSiklusText.text = "Masa Haid: Hari ke-$dayNumToday (maks $maksHaidMazhab hari)"
        } else {
            progressSiklus.max = minSuciMazhab
            progressSiklus.progress = dayNumToday.coerceIn(0, minSuciMazhab)
            tvProgressSiklusText.text = "Masa Suci: Hari ke-$dayNumToday dari minimal $minSuciMazhab hari"
        }
    }

    private fun showCatatTubuhDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_catat_tubuh, null)
        val dialog = AlertDialog.Builder(requireContext()).setView(dialogView).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val tvTanggal = dialogView.findViewById<TextView>(R.id.tvDialogTanggalTubuh)
        val etSuhu = dialogView.findViewById<EditText>(R.id.etInputSuhuDialog)
        val etBerat = dialogView.findViewById<EditText>(R.id.etInputBeratDialog)
        val tvRiwayat = dialogView.findViewById<TextView>(R.id.tvRiwayatTubuhDialog)

        tvTanggal.text = "Tanggal pencatatan: $selectedDateLabel"
        val currentSuhu = tvSuhu.text.toString().replace(" °C", "").replace("• Belum dicatat", "")
        val currentBerat = tvBerat.text.toString().replace(" kg", "").replace("• Belum dicatat", "")
        if (currentSuhu.isNotEmpty()) etSuhu.setText(currentSuhu)
        if (currentBerat.isNotEmpty()) etBerat.setText(currentBerat)
        if (currentSuhu.isNotEmpty() || currentBerat.isNotEmpty()) {
            tvRiwayat.text = "Data tersimpan saat ini: Suhu ${currentSuhu.ifEmpty { "-" }} °C • Berat ${currentBerat.ifEmpty { "-" }} kg"
        }

        dialogView.findViewById<Button>(R.id.btnBatalTubuh).setOnClickListener { dialog.dismiss() }
        dialogView.findViewById<Button>(R.id.btnSimpanTubuh).setOnClickListener {
            val suhuInput = etSuhu.text.toString().trim()
            val beratInput = etBerat.text.toString().trim()
            if (suhuInput.isEmpty() && beratInput.isEmpty()) {
                Toast.makeText(requireContext(), "Isi suhu atau berat badan terlebih dahulu", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val prefsEditor = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE).edit()
            if (suhuInput.isNotEmpty()) {
                tvSuhu.text = "$suhuInput °C"
                prefsEditor.putString("suhu_terakhir", "$suhuInput °C")
            }
            if (beratInput.isNotEmpty()) {
                tvBerat.text = "$beratInput kg"
                prefsEditor.putString("berat_terakhir", "$beratInput kg")
            }
            prefsEditor.apply()

            tvInfoTerakhirTubuh.text = "✓ Tersimpan pada $selectedDateLabel"
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (uid != null) {
                val updates = hashMapOf<String, Any>("tanggalCatatTubuh" to selectedDateLabel)
                if (suhuInput.isNotEmpty()) {
                    updates["suhuBasalText"] = suhuInput
                    updates["suhuTerakhir"] = "$suhuInput °C"
                    suhuInput.toDoubleOrNull()?.let { updates["suhuBasal"] = it }
                }
                if (beratInput.isNotEmpty()) {
                    updates["beratBadanText"] = beratInput
                    updates["beratTerakhir"] = "$beratInput kg"
                    beratInput.toDoubleOrNull()?.let { updates["beratBadan"] = it }
                }
                val db = FirebaseFirestore.getInstance()
                db.collection("users").document(uid).set(updates, SetOptions.merge())
                db.collection("users").document(uid).collection("body_logs").document(selectedDateKey)
                    .set(updates, SetOptions.merge())
            }
            Toast.makeText(requireContext(), "Data tubuh tersimpan permanen! ✓", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun renderCalendar() {
        layoutDays.removeAllViews()
        val monthTitle = monthYearFormat.format(displayedCal.time).replaceFirstChar { it.uppercase() }
        tvHeaderBulan.text = monthTitle
        tvGridMonth.text = monthTitle

        val totalDays = displayedCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val firstDayOfWeek = displayedCal.get(Calendar.DAY_OF_WEEK)
        val startOffset = firstDayOfWeek - 1
        val todayKey = keyFormat.format(todayCal.time)
        val predictedKeys = getPredictedPeriodKeys()
        val reminderKeys = getReminderKeys()

        val cells = mutableListOf<Int>()
        repeat(startOffset) { cells.add(0) }
        for (d in 1..totalDays) { cells.add(d) }
        while (cells.size % 7 != 0) { cells.add(0) }

        cells.chunked(7).forEach { week ->
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = 7f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
            }
            week.forEach { day ->
                val cellContainer = FrameLayout(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 102, 1f).apply {
                        setMargins(3, 2, 3, 2)
                    }
                }
                if (day > 0) {
                    val cellCal = (displayedCal.clone() as Calendar).apply {
                        set(Calendar.DAY_OF_MONTH, day)
                    }
                    val cellKey = keyFormat.format(cellCal.time)
                    val (isPeriod, dayNumCell) = getPhaseDayInfo(cellCal)
                    val isSelected = cellKey == selectedDateKey

                    val bgDrawable = GradientDrawable().apply {
                        cornerRadius = 22f
                        when {
                            isPeriod -> setColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
                            cellKey == todayKey -> setColor(Color.parseColor("#FCE4EC"))
                            reminderKeys.contains(cellKey) -> setColor(Color.parseColor("#F3E5F5"))
                            predictedKeys.contains(cellKey) -> {
                                setColor(Color.TRANSPARENT)
                                setStroke(3, ContextCompat.getColor(requireContext(), R.color.primary_berry), 10f, 8f)
                            }
                            else -> setColor(Color.TRANSPARENT)
                        }
                        if (isSelected) {
                            setStroke(5, Color.parseColor("#3F51B5"))
                        }
                    }
                    cellContainer.background = bgDrawable

                    val tvCycleMini = TextView(requireContext()).apply {
                        text = when {
                            isPeriod -> dayNumCell.toString()
                            reminderKeys.contains(cellKey) -> "🔔$dayNumCell"
                            dayNumCell > 0 -> dayNumCell.toString()
                            else -> ""
                        }
                        textSize = 9f
                        setTextColor(
                            when {
                                isPeriod -> Color.parseColor("#FCE4EC")
                                reminderKeys.contains(cellKey) -> Color.parseColor("#5E35B1")
                                else -> Color.parseColor("#2E7D32")
                            }
                        )
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.TOP or Gravity.END
                        ).apply {
                            topMargin = 6
                            rightMargin = 8
                        }
                    }

                    val tvDay = TextView(requireContext()).apply {
                        text = day.toString()
                        textSize = 14f
                        gravity = Gravity.CENTER
                        setTypeface(null, if (isPeriod || cellKey == todayKey || isSelected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                        setTextColor(
                            when {
                                isPeriod -> ContextCompat.getColor(requireContext(), R.color.card_white)
                                cellKey == todayKey -> ContextCompat.getColor(requireContext(), R.color.primary_berry)
                                else -> ContextCompat.getColor(requireContext(), R.color.text_main)
                            }
                        )
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        ).apply {
                            topMargin = 10
                        }
                    }

                    cellContainer.addView(tvCycleMini)
                    cellContainer.addView(tvDay)
                    cellContainer.setOnClickListener {
                        selectedDateKey = cellKey
                        selectedDateLabel = fullDateFormat.format(cellCal.time)
                        selectedCal = cellCal
                        tvSelectedDate.text = selectedDateLabel
                        simpanTanggalDipilihKePrefs(selectedDateKey)
                        toggleTanggalHaidLangsung(cellCal)
                    }
                }
                row.addView(cellContainer)
            }
            layoutDays.addView(row)
        }
    }
}