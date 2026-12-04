package com.example.periodtracker

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SymptomsActivity : AppCompatActivity() {

    data class SymptomItem(val emoji: String, var label: String)

    private val selectedSymptoms = mutableSetOf<String>()
    private var isEditMode = false

    private val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val displayDateFormat = SimpleDateFormat("d MMMM yyyy", Locale("id", "ID"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_symptoms)

        val container = findViewById<LinearLayout>(R.id.containerSymptomCategories)
        val btnEditMode = findViewById<ImageView>(R.id.btnEditSymptomMode)
        val tvEditBanner = findViewById<TextView>(R.id.tvEditModeBanner)

        val todayDate = Date()
        val todayKey = keyFormat.format(todayDate)
        val todayDisplay = displayDateFormat.format(todayDate)
        val prefs = getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)

        // Muat gejala hari ini yang sudah tersimpan sebelumnya agar tetap tersorot saat dibuka
        val savedToday = prefs.getStringSet("symptoms_$todayKey", emptySet()) ?: emptySet()
        selectedSymptoms.clear()
        selectedSymptoms.addAll(savedToday)

        findViewById<ImageView>(R.id.btnBackSymptoms).setOnClickListener { finish() }

        btnEditMode.setOnClickListener {
            isEditMode = !isEditMode
            tvEditBanner.visibility = if (isEditMode) View.VISIBLE else View.GONE
            Toast.makeText(
                this,
                if (isEditMode) "Ketuk emot mana saja untuk mengubah namanya" else "Mode pilih gejala aktif",
                Toast.LENGTH_SHORT
            ).show()
        }

        val categories = linkedMapOf(
            "Aliran Haid" to mutableListOf(
                SymptomItem("💧", "Flek / Bercak"),
                SymptomItem("🩸", "Aliran Ringan"),
                SymptomItem("🔴", "Aliran Sedang"),
                SymptomItem("🌊", "Aliran Deras"),
                SymptomItem("🫧", "Gumpalan Darah"),
                SymptomItem("🤍", "Tidak Haid")
            ),
            "Nyeri & Payudara" to mutableListOf(
                SymptomItem("🌸", "Sakit Payudara"),
                SymptomItem("🎈", "Payudara Bengkak"),
                SymptomItem("⚡", "Kram Perut"),
                SymptomItem("🦴", "Nyeri Punggung"),
                SymptomItem("😣", "Nyeri Panggul"),
                SymptomItem("🦵", "Pegal Paha & Kaki"),
                SymptomItem("💪", "Nyeri Otot & Sendi"),
                SymptomItem("💥", "Nyeri Ovulasi")
            ),
            "Kepala & Kondisi Tubuh" to mutableListOf(
                SymptomItem("🤕", "Sakit Kepala"),
                SymptomItem("🤯", "Migrain"),
                SymptomItem("😵‍💫", "Pusing / Kunang"),
                SymptomItem("🥵", "Geraha / Hot Flash"),
                SymptomItem("🥶", "Menggigil"),
                SymptomItem("💦", "Keringat Malam"),
                SymptomItem("🤒", "Merasa Demam"),
                SymptomItem("💢", "Gejala PMS")
            ),
            "Perut & Pencernaan" to mutableListOf(
                SymptomItem("🎈", "Perut Kembung"),
                SymptomItem("🤢", "Mual"),
                SymptomItem("💩", "Sembelit"),
                SymptomItem("🧻", "Diare"),
                SymptomItem("🔥", "Asam Lambung"),
                SymptomItem("🍰", "Ngidam Manis"),
                SymptomItem("🍗", "Nafsu Makan Naik"),
                SymptomItem("🍽️", "Hilang Nafsu Makan")
            ),
            "Kulit & Keputihan" to mutableListOf(
                SymptomItem("🍓", "Jerawat Hormonal"),
                SymptomItem("✨", "Kulit Berminyak"),
                SymptomItem("🏜️", "Kulit Kering"),
                SymptomItem("🥛", "Keputihan Putih"),
                SymptomItem("🥚", "Lendir Subur"),
                SymptomItem("🌊", "Keputihan Encer"),
                SymptomItem("🍯", "Lengket"),
                SymptomItem("🩹", "Iritasi Area V")
            ),
            "Emosi & Energi" to mutableListOf(
                SymptomItem("😠", "Mudah Marah"),
                SymptomItem("😢", "Sensitif / Sedih"),
                SymptomItem("😰", "Cemas"),
                SymptomItem("🎭", "Mood Swing"),
                SymptomItem("😴", "Sangat Ngantuk"),
                SymptomItem("🪫", "Lemas / Lelah"),
                SymptomItem("🦉", "Susah Tidur"),
                SymptomItem("😊", "Tenang & Bahagia")
            )
        )

        categories.forEach { (categoryName, items) ->
            val card = MaterialCardView(this).apply {
                setCardBackgroundColor(ContextCompat.getColor(context, R.color.card_white))
                radius = 48f
                cardElevation = 2f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 32 }
            }

            val cardInner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(36, 36, 36, 36)
            }

            val tvTitle = TextView(this).apply {
                text = categoryName
                textSize = 18f
                setTextColor(ContextCompat.getColor(context, R.color.text_main))
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 24 }
            }
            cardInner.addView(tvTitle)

            items.chunked(4).forEach { rowItems ->
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    weightSum = 4f
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 24 }
                }

                rowItems.forEach { item ->
                    val isAlreadySelected = selectedSymptoms.any { it.equals(item.label, ignoreCase = true) }

                    val itemBox = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }

                    val tvEmoji = TextView(this).apply {
                        text = item.emoji
                        textSize = 26f
                        gravity = Gravity.CENTER
                        setBackgroundResource(
                            if (isAlreadySelected) R.drawable.bg_pill_selected else R.drawable.bg_pill_unselected
                        )
                        layoutParams = LinearLayout.LayoutParams(135, 135)
                    }

                    val tvLabel = TextView(this).apply {
                        text = item.label
                        textSize = 12f
                        gravity = Gravity.CENTER
                        maxLines = 2
                        setTextColor(
                            ContextCompat.getColor(
                                this@SymptomsActivity,
                                if (isAlreadySelected) R.color.primary_berry else R.color.text_muted
                            )
                        )
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = 10 }
                    }

                    itemBox.setOnClickListener {
                        if (isEditMode) {
                            val input = EditText(this).apply { setText(item.label) }
                            AlertDialog.Builder(this)
                                .setTitle("Ubah Nama Gejala (${item.emoji})")
                                .setView(input)
                                .setPositiveButton("Simpan") { _, _ ->
                                    val newName = input.text.toString().trim()
                                    if (newName.isNotEmpty()) {
                                        selectedSymptoms.remove(item.label)
                                        item.label = newName
                                        tvLabel.text = newName
                                    }
                                }
                                .setNegativeButton("Batal", null)
                                .show()
                        } else {
                            val existingMatch = selectedSymptoms.firstOrNull { it.equals(item.label, ignoreCase = true) }
                            if (existingMatch != null) {
                                selectedSymptoms.remove(existingMatch)
                                tvEmoji.setBackgroundResource(R.drawable.bg_pill_unselected)
                                tvLabel.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
                            } else {
                                selectedSymptoms.add(item.label)
                                tvEmoji.setBackgroundResource(R.drawable.bg_pill_selected)
                                tvLabel.setTextColor(ContextCompat.getColor(this, R.color.primary_berry))
                            }
                        }
                    }

                    itemBox.addView(tvEmoji)
                    itemBox.addView(tvLabel)
                    rowLayout.addView(itemBox)
                }

                cardInner.addView(rowLayout)
            }

            card.addView(cardInner)
            container.addView(card)
        }

        findViewById<Button>(R.id.btnSimpanGejala).setOnClickListener {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            val gejalaList = selectedSymptoms.toList()
            val gejalaStr = if (gejalaList.isEmpty()) "Tidak ada gejala" else gejalaList.joinToString(", ")

            // 1. Simpan ke SharedPreferences agar langsung muncul di kartu "Gejala saya hari ini" pada Beranda
            prefs.edit()
                .putStringSet("symptoms_$todayKey", selectedSymptoms.toSet())
                .apply()

            // 2. Simpan ke Firestore (daily_symptoms + users + period_logs)
            if (uid != null) {
                val db = FirebaseFirestore.getInstance()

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
                    .set(
                        hashMapOf(
                            "tanggal" to todayKey,
                            "gejalaHariIni" to gejalaList
                        ),
                        SetOptions.merge()
                    )

                val logsRef = db.collection("period_logs")
                val docId = logsRef.document().id
                val entry = DiaryEntry(
                    id = docId,
                    userId = uid,
                    tanggal = todayDisplay,
                    mood = "Tercatat",
                    gejala = gejalaStr,
                    aliran = "Normal",
                    catatan = "Dicatat dari Gejala Saya"
                )
                logsRef.document(docId).set(entry)
            }

            Toast.makeText(this, "Gejala disimpan ke Beranda: $gejalaStr 🌸", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}