package com.example.periodtracker

import android.content.Context
import android.os.Bundle
import android.os.CountDownTimer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class CareFragment : Fragment() {

    data class CareGuide(
        val title: String,
        val badge: String,
        val desc: String,
        val step1: String,
        val step2: String,
        val step3: String,
        val step4: String,
        val eatDrink: String,
        val avoid: String,
        val buttonText: String,
        val durationMinutes: Int
    )

    private var timer: CountDownTimer? = null
    private lateinit var cardActiveTimer: MaterialCardView
    private lateinit var tvSessionTitle: TextView
    private lateinit var tvCountdown: TextView
    private var currentDurationMinutes = 12
    private var currentSessionName = "Meredakan sakit haid"

    private val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val displayDateFormat = SimpleDateFormat("d MMM yyyy", Locale("id", "ID"))

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_care, container, false)

        cardActiveTimer = view.findViewById(R.id.cardActiveTimer)
        tvSessionTitle = view.findViewById(R.id.tvActiveSessionTitle)
        tvCountdown = view.findViewById(R.id.tvCountdownTimer)

        val tvJudul = view.findViewById<TextView>(R.id.tvDetailJudul)
        val tvBadge = view.findViewById<TextView>(R.id.tvDetailBadge)
        val tvDesc = view.findViewById<TextView>(R.id.tvDetailDeskripsi)
        val tvL1 = view.findViewById<TextView>(R.id.tvLangkah1)
        val tvL2 = view.findViewById<TextView>(R.id.tvLangkah2)
        val tvL3 = view.findViewById<TextView>(R.id.tvLangkah3)
        val tvL4 = view.findViewById<TextView>(R.id.tvLangkah4)
        val tvMakan = view.findViewById<TextView>(R.id.tvMakanMinum)
        val tvKurangi = view.findViewById<TextView>(R.id.tvKurangi)
        val btnPanduan = view.findViewById<Button>(R.id.btnMulaiPanduanGejala)

        val guides = mapOf(
            R.id.pillKeluhan1 to CareGuide(
                "Kram perut", "Paling sering",
                "Terjadi karena rahim berkontraksi untuk meluruhkan dindingnya. Biasanya terasa paling kuat 1-2 hari pertama haid.",
                "Kompres hangat di perut bagian bawah selama 15-20 menit. Pakai botol hangat yang dibungkus kain.",
                "Berbaring miring, tekuk lutut ke arah dada, lalu tarik napas dalam selama 3-5 menit.",
                "Pijat lembut perut bawah dengan gerakan melingkar searah jarum jam.",
                "Bila masih nyeri, obat pereda nyeri bisa diminum sesuai petunjuk kemasan sesudah makan.",
                "Air hangat, teh jahe, pisang, dan kacang-kacangan",
                "Kafein, makanan asin dan berlemak, serta minuman dingin berlebih",
                "Mulai sesi yoga & kompres • 12 mnt", 12
            ),
            R.id.pillKeluhan2 to CareGuide(
                "Sakit punggung", "Otot tegang",
                "Kontraksi rahim dapat menjalar ke saraf di area punggung bawah dan pinggang selama masa haid.",
                "Tempelkan kompres hangat di area punggung bawah selama 15 menit untuk melemaskan otot.",
                "Lakukan peregangan ringan seperti pose Child's Pose di atas matras atau kasur.",
                "Tidur telentang dengan meletakkan bantal di bawah lutut untuk mengurangi tekanan pinggang.",
                "Hindari duduk terlalu lama tanpa sandaran dan berdiri tegak saat beraktivitas.",
                "Air putih hangat, alpukat, ikan, dan susu hangat",
                "Makanan tinggi gula, gorengan, dan mengangkat beban berat",
                "Mulai sesi peregangan punggung • 10 mnt", 10
            ),
            R.id.pillKeluhan3 to CareGuide(
                "Sakit kepala", "Hormonal",
                "Penurunan kadar hormon estrogen menjelang atau saat haid sering memicu sakit kepala dan migrain ringan.",
                "Istirahat di ruang tenang, sejuk, dan redup cahaya selama 10-15 menit.",
                "Kompres dingin di area dahi atau pelipis untuk meredakan denyut kepala.",
                "Minum segelas besar air putih secara perlahan untuk mencegah dehidrasi.",
                "Pijat lembut area pelipis dan pangkal leher dengan ujung jari.",
                "Air putih cukup, semangka, bayam, dan kacang almond",
                "Kopi berlebih, cokelat pekat, keju tua, dan begadang",
                "Mulai sesi relaksasi kepala • 8 mnt", 8
            ),
            R.id.pillKeluhan4 to CareGuide(
                "Kembung & mual", "Pencernaan",
                "Perubahan hormon progesteron membuat pencernaan melambat dan tubuh menahan lebih banyak cairan.",
                "Makan dalam porsi kecil namun lebih sering agar lambung tidak terasa penuh.",
                "Seduh teh jahe hangat atau daun peppermint untuk meredakan rasa mual.",
                "Jalan santai di dalam rumah selama 10 menit setelah makan untuk melancarkan gas.",
                "Gunakan pakaian dan celana dengan karet pinggang yang longgar dan nyaman.",
                "Teh jahe, pepaya, yoghurt, dan sup kaldu hangat",
                "Makanan tinggi garam, gorengan, dan minuman bersoda",
                "Mulai sesi napas & pencernaan • 6 mnt", 6
            ),
            R.id.pillKeluhan5 to CareGuide(
                "Mood naik-turun", "Emosi",
                "Fluktuasi hormon memengaruhi kadar serotonin di otak sehingga perasaan menjadi lebih sensitif.",
                "Lakukan jalan kaki santai di luar ruangan selama 15-20 menit untuk menghirup udara segar.",
                "Tarik napas dalam 4 detik, tahan 4 detik, lalu hembuskan 6 detik untuk menenangkan pikiran.",
                "Tuliskan hal-hal yang kamu rasakan atau dengarkan musik menenangkan.",
                "Pastikan durasi tidur malam tercukupi antara 7 hingga 8 jam.",
                "Dark chocolate secukupnya, pisang, oat, dan teh chamomile",
                "Kafein berlebih, minuman manis kemasan, dan stres berlebih",
                "Mulai sesi ketenangan diri • 10 mnt", 10
            ),
            R.id.pillKeluhan6 to CareGuide(
                "Lelah", "Energi rendah",
                "Kehilangan darah haid dan perubahan hormon membuat tubuh membutuhkan waktu pemulihan lebih banyak.",
                "Tidur siang singkat (power nap) selama 20 menit di siang hari bila memungkinkan.",
                "Lakukan peregangan ringan di tempat tidur untuk melancarkan aliran darah.",
                "Kurangi jadwal aktivitas berat dan prioritaskan pekerjaan utama saja.",
                "Tidur lebih awal di malam hari agar tubuh pulih optimal.",
                "Daging tanpa lemak, bayam, telur, dan buah kaya vitamin C",
                "Makanan cepat saji, gula berlebih, dan begadang",
                "Mulai sesi istirahat rileks • 15 mnt", 15
            ),
            R.id.pillKeluhan7 to CareGuide(
                "Payudara nyeri", "Sensitif",
                "Peningkatan hormon menjelang haid membuat jaringan payudara menahan cairan dan terasa kencang.",
                "Gunakan bra berbahan katun lembut tanpa kawat yang menopang dengan nyaman.",
                "Kompres hangat atau dingin pada area payudara selama 10-15 menit.",
                "Hindari aktivitas lompat atau lari intensitas tinggi sementara waktu.",
                "Mandi air hangat untuk membantu merilekskan otot dada dan bahu.",
                "Sayuran hijau, biji-bijian, kacang kenari, dan air putih",
                "Kafein (kopi/teh pekat) dan makanan terlalu asin",
                "Mulai sesi relaksasi bahu & dada • 8 mnt", 8
            ),
            R.id.pillKeluhan8 to CareGuide(
                "Jerawat", "Kulit",
                "Lonjakan hormon androgen menjelang haid memicu produksi minyak berlebih pada pori-pori wajah.",
                "Cuci muka dengan pembersih wajah yang lembut maksimal dua kali sehari.",
                "Gunakan pelembap ringan berbahan dasar air (non-comedogenic) agar kulit tetap terhidrasi.",
                "Hindari menyentuh atau memencet jerawat agar tidak meninggalkan bekas.",
                "Ganti sarung bantal dan handuk wajah secara rutin setiap beberapa hari.",
                "Air putih 8 gelas, tomat, wortel, dan buah beri",
                "Susu tinggi lemak, makanan berminyak, dan gula berlebih",
                "Mulai sesi perawatan kulit • 5 mnt", 5
            )
        )

        val pillViews = guides.keys.map { view.findViewById<TextView>(it) }

        guides.forEach { (pillId, guide) ->
            val pillView = view.findViewById<TextView>(pillId)
            pillView.setOnClickListener {
                pillViews.forEach { pv ->
                    pv.setBackgroundResource(R.drawable.bg_pill_unselected)
                    pv.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_main))
                }
                pillView.setBackgroundResource(R.drawable.bg_pill_selected)
                pillView.setTextColor(ContextCompat.getColor(requireContext(), R.color.card_white))

                tvJudul.text = guide.title
                tvBadge.text = guide.badge
                tvDesc.text = guide.desc
                tvL1.text = guide.step1
                tvL2.text = guide.step2
                tvL3.text = guide.step3
                tvL4.text = guide.step4
                tvMakan.text = guide.eatDrink
                tvKurangi.text = guide.avoid
                btnPanduan.text = guide.buttonText

                currentDurationMinutes = guide.durationMinutes
                currentSessionName = guide.title
            }
        }

        view.findViewById<Button>(R.id.btnMulaiSesi1).setOnClickListener {
            startCareTimer("Meredakan sakit haid", 12 * 60 * 1000L)
        }
        view.findViewById<Button>(R.id.btnMulaiSesi2).setOnClickListener {
            startCareTimer("Pijat kaki untuk kram", 6 * 60 * 1000L)
        }

        btnPanduan.setOnClickListener {
            startCareTimer("Panduan: $currentSessionName", currentDurationMinutes * 60 * 1000L)
        }

        view.findViewById<Button>(R.id.btnStopTimer).setOnClickListener {
            timer?.cancel()
            cardActiveTimer.visibility = View.GONE
            Toast.makeText(requireContext(), "Sesi perawatan selesai! 🌸", Toast.LENGTH_SHORT).show()
        }

        syncCycleWithCalendar(view)
        return view
    }

    override fun onResume() {
        super.onResume()
        view?.let { syncCycleWithCalendar(it) }
    }

    private fun resetTime(cal: Calendar): Calendar {
        return (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    private fun syncCycleWithCalendar(rootView: View) {
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        val selectedKey = prefs.getString("selectedCalendarDateKey", null)

        val targetCal = Calendar.getInstance()
        if (!selectedKey.isNullOrEmpty()) {
            keyFormat.parse(selectedKey)?.let { targetCal.time = it }
        }
        val targetDateKey = keyFormat.format(targetCal.time)
        val targetDateLabel = displayDateFormat.format(targetCal.time).uppercase()

        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance().collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (!isAdded) return@addOnSuccessListener
                val panjangSiklus = (doc.getLong("panjangSiklus") ?: 26L).toInt()
                val lamaHaid = (doc.getLong("lamaHaid") ?: 10L).toInt().coerceAtLeast(1)
                val minSuciMazhab = (doc.getLong("minSuciMazhab") ?: 15L).toInt()

                @Suppress("UNCHECKED_CAST")
                val savedDates = (doc.get("markedPeriodDates") as? List<String>)?.toSet() ?: emptySet()

                val isHaid: Boolean
                val dayNumber: Int

                if (savedDates.contains(targetDateKey)) {
                    isHaid = true
                    var haidKe = 1
                    val temp = targetCal.clone() as Calendar
                    while (true) {
                        temp.add(Calendar.DAY_OF_MONTH, -1)
                        if (savedDates.contains(keyFormat.format(temp.time))) {
                            haidKe++
                        } else {
                            break
                        }
                    }
                    dayNumber = haidKe
                } else {
                    isHaid = false
                    val lastPeriodKeyBefore = savedDates.filter { it < targetDateKey }.maxOrNull()
                    dayNumber = if (lastPeriodKeyBefore != null) {
                        val lastPeriodDate = keyFormat.parse(lastPeriodKeyBefore)
                        if (lastPeriodDate != null) {
                            val lastPeriodCal = Calendar.getInstance().apply { time = lastPeriodDate }
                            ((resetTime(targetCal).timeInMillis - resetTime(lastPeriodCal).timeInMillis) / (1000 * 60 * 60 * 24)).toInt().coerceAtLeast(1)
                        } else 1
                    } else {
                        1
                    }
                }

                val tvHeader = rootView.findViewById<TextView?>(R.id.tvCareCycleHeader)
                val tvDesc = rootView.findViewById<TextView?>(R.id.tvCareCycleDesc)

                val totalSuci = (panjangSiklus - lamaHaid).coerceAtLeast(minSuciMazhab)
                val akhirPascaSuci = (totalSuci / 3).coerceAtLeast(3)
                val akhirTengahSuci = ((totalSuci * 2) / 3).coerceAtLeast(akhirPascaSuci + 2)

                rootView.findViewById<TextView?>(R.id.tvSubFaseHaid)?.text = "Haid ke-1 - $lamaHaid"
                rootView.findViewById<TextView?>(R.id.tvSubFasePasca)?.text = "Suci ke-1 - $akhirPascaSuci"
                rootView.findViewById<TextView?>(R.id.tvSubFaseTengah)?.text = "Suci ke-${akhirPascaSuci + 1} - $akhirTengahSuci"
                rootView.findViewById<TextView?>(R.id.tvSubFaseJelangkHaid)?.text = "Suci ke-${akhirTengahSuci + 1} - $totalSuci"

                val cardHaid = rootView.findViewById<LinearLayout?>(R.id.cardFaseHaid)
                val cardPasca = rootView.findViewById<LinearLayout?>(R.id.cardFasePasca)
                val cardTengah = rootView.findViewById<LinearLayout?>(R.id.cardFaseTengah)
                val cardJelang = rootView.findViewById<LinearLayout?>(R.id.cardFaseJelangkHaid)

                val tvTitleHaid = rootView.findViewById<TextView?>(R.id.tvTitleFaseHaid)
                val tvTitlePasca = rootView.findViewById<TextView?>(R.id.tvTitleFasePasca)
                val tvTitleTengah = rootView.findViewById<TextView?>(R.id.tvTitleFaseTengah)
                val tvTitleJelang = rootView.findViewById<TextView?>(R.id.tvTitleFaseJelangkHaid)

                tvTitleHaid?.text = "Haid"
                tvTitlePasca?.text = "Pasca-haid"
                tvTitleTengah?.text = "Pertengahan"
                tvTitleJelang?.text = "Menjelang haid"

                listOfNotNull(cardHaid, cardPasca, cardTengah, cardJelang).forEach {
                    it.background = null
                }

                when {
                    isHaid -> {
                        tvHeader?.text = "$targetDateLabel • MASA HAID KE-$dayNumber"
                        tvDesc?.text = "Kamu sedang dalam masa haid hari ke-$dayNumber. Perbanyak istirahat, kompres hangat perut, dan penuhi asupan zat besi."
                        tvTitleHaid?.text = "Haid • kamu di sini"
                        cardHaid?.setBackgroundResource(R.drawable.bg_pill_unselected)
                    }
                    dayNumber <= akhirPascaSuci -> {
                        tvHeader?.text = "$targetDateLabel • MASA SUCI KE-$dayNumber"
                        tvDesc?.text = "Kamu berada di masa suci ke-$dayNumber (pasca-haid). Energi mulai meningkat kembali, waktu yang pas untuk olahraga ringan."
                        tvTitlePasca?.text = "Pasca-haid • kamu di sini"
                        cardPasca?.setBackgroundResource(R.drawable.bg_pill_unselected)
                    }
                    dayNumber <= akhirTengahSuci -> {
                        tvHeader?.text = "$targetDateLabel • MASA SUCI KE-$dayNumber"
                        tvDesc?.text = "Kamu berada di masa suci ke-$dayNumber (pertengahan). Energi stabil, cocok untuk aktivitas harian dan menjaga hidrasi tubuh."
                        tvTitleTengah?.text = "Pertengahan • kamu di sini"
                        cardTengah?.setBackgroundResource(R.drawable.bg_pill_unselected)
                    }
                    else -> {
                        tvHeader?.text = "$targetDateLabel • MASA SUCI KE-$dayNumber"
                        tvDesc?.text = "Kamu berada di masa suci ke-$dayNumber (menjelang haid berikutnya). Kurangi garam & kafein, tidur cukup, dan siapkan pembalut."
                        tvTitleJelang?.text = "Menjelang haid • kamu di sini"
                        cardJelang?.setBackgroundResource(R.drawable.bg_pill_unselected)
                    }
                }
            }
    }

    private fun startCareTimer(title: String, durationMs: Long) {
        timer?.cancel()
        cardActiveTimer.visibility = View.VISIBLE
        tvSessionTitle.text = title

        timer = object : CountDownTimer(durationMs, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val minutes = (millisUntilFinished / 1000) / 60
                val seconds = (millisUntilFinished / 1000) % 60
                tvCountdown.text = String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
            }

            override fun onFinish() {
                cardActiveTimer.visibility = View.GONE
                Toast.makeText(requireContext(), "Sesi selesai! Tubuhmu pasti lebih rileks 🌸", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        timer?.cancel()
    }
}