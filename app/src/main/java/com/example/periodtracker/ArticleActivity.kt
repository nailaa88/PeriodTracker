package com.example.periodtracker

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class ArticleActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_article)

        findViewById<TextView>(R.id.btnBackArtikel).setOnClickListener { finish() }

        val articles = mapOf(
            R.id.cardArt1 to Pair("Empat Fase Siklus Haid", "Siklus haid terdiri dari fase menstruasi, fase folikuler, ovulasi, dan fase luteal yang masing-masing memengaruhi energi serta suasana hatimu."),
            R.id.cardArt2 to Pair("Kram Saat Haid", "Kram ringan adalah hal wajar akibat kontraksi rahim. Kompres hangat dan cukup minum air putih membantu meredakannya. Segera ke dokter jika nyeri mengganggu aktivitas."),
            R.id.cardArt3 to Pair("Makanan Meringankan PMS", "Perbanyak konsumsi air putih, pisang, cokelat hitam, sayuran hijau, dan kurangi kafein berlebih untuk mengurangi kembung saat PMS."),
            R.id.cardArt4 to Pair("Menghitung Masa Subur", "Ovulasi umumnya terjadi sekitar 14 hari sebelum jadwal haid berikutnya dimulai.")
        )

        articles.forEach { (id, content) ->
            findViewById<TextView>(id).setOnClickListener {
                AlertDialog.Builder(this)
                    .setTitle(content.first)
                    .setMessage(content.second)
                    .setPositiveButton("Tutup", null)
                    .show()
            }
        }
    }
}