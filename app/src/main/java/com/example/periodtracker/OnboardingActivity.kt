package com.example.periodtracker

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class OnboardingActivity : AppCompatActivity() {

    private var selectedMazhab = "Syafi'i"
    private var maksHaid = 15
    private var minSuci = 15

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("PeriodTrackerPrefs", MODE_PRIVATE)
        val isDark = prefs.getBoolean("dark_mode_enabled", false)
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
            if (isDark) androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
            else androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO
        )
        setContentView(R.layout.activity_onboarding)

        val cardSyafii = findViewById<LinearLayout>(R.id.cardMazhabSyafii)
        val cardHanafi = findViewById<LinearLayout>(R.id.cardMazhabHanafi)
        val cardMaliki = findViewById<LinearLayout>(R.id.cardMazhabMaliki)
        val cardHambali = findViewById<LinearLayout>(R.id.cardMazhabHambali)

        val tvTitleSyafii = findViewById<TextView>(R.id.tvTitleSyafii)
        val tvSubSyafii = findViewById<TextView>(R.id.tvSubSyafii)
        val tvTitleHanafi = findViewById<TextView>(R.id.tvTitleHanafi)
        val tvSubHanafi = findViewById<TextView>(R.id.tvSubHanafi)
        val tvTitleMaliki = findViewById<TextView>(R.id.tvTitleMaliki)
        val tvSubMaliki = findViewById<TextView>(R.id.tvSubMaliki)
        val tvTitleHambali = findViewById<TextView>(R.id.tvTitleHambali)
        val tvSubHambali = findViewById<TextView>(R.id.tvSubHambali)
        val tvInfo = findViewById<TextView>(R.id.tvInfoMazhabDipilih)

        val cards = listOf(cardSyafii, cardHanafi, cardMaliki, cardHambali)
        val titles = listOf(tvTitleSyafii, tvTitleHanafi, tvTitleMaliki, tvTitleHambali)
        val subs = listOf(tvSubSyafii, tvSubHanafi, tvSubMaliki, tvSubHambali)

        fun pilihMazhab(index: Int, nama: String, maxH: Int, minS: Int) {
            selectedMazhab = nama
            maksHaid = maxH
            minSuci = minS

            cards.forEachIndexed { i, card ->
                if (i == index) {
                    card.setBackgroundResource(R.drawable.bg_pill_selected)
                    titles[i].setTextColor(ContextCompat.getColor(this, R.color.card_white))
                    subs[i].setTextColor(Color.parseColor("#FCE4EC"))
                } else {
                    card.setBackgroundResource(R.drawable.bg_pill_unselected)
                    titles[i].setTextColor(ContextCompat.getColor(this, R.color.text_main))
                    subs[i].setTextColor(ContextCompat.getColor(this, R.color.text_muted))
                }
            }

            tvInfo.text = "✓ $nama: Haid maks $maxH hari • Masa suci min $minS hari"
            simpanPreferensiMazhab()
        }

        cardSyafii.setOnClickListener { pilihMazhab(0, "Syafi'i", 15, 15) }
        cardHanafi.setOnClickListener { pilihMazhab(1, "Hanafi", 10, 15) }
        cardMaliki.setOnClickListener { pilihMazhab(2, "Maliki", 15, 15) }
        cardHambali.setOnClickListener { pilihMazhab(3, "Hambali", 15, 13) }

        // Simpan pilihan default (Syafi'i) sejak awal
        simpanPreferensiMazhab()

        findViewById<Button>(R.id.btnMulai).setOnClickListener {
            simpanPreferensiMazhab()
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        findViewById<TextView>(R.id.tvSudahPunyaAkun).setOnClickListener {
            simpanPreferensiMazhab()
            startActivity(Intent(this, LoginActivity::class.java))
        }
    }

    private fun simpanPreferensiMazhab() {
        val prefs = getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("namaMazhab", selectedMazhab)
            .putInt("maksHaidMazhab", maksHaid)
            .putInt("minSuciMazhab", minSuci)
            .apply()

        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid != null) {
            val data = hashMapOf<String, Any>(
                "namaMazhab" to selectedMazhab,
                "maksHaidMazhab" to maksHaid,
                "minSuciMazhab" to minSuci,
                "mazhab" to "$selectedMazhab • haid paling lama $maksHaid hari"
            )
            FirebaseFirestore.getInstance().collection("users").document(uid)
                .set(data, SetOptions.merge())
        }
    }
}