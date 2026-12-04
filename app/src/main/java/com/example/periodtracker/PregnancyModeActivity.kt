package com.example.periodtracker

import android.app.DatePickerDialog
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class PregnancyModeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pregnancy_mode)

        val prefs = getSharedPreferences("PeriodTrackerPrefs", MODE_PRIVATE)
        val localeId = Locale("id", "ID")
        val dateFmt = SimpleDateFormat("d MMMM yyyy", localeId)

        // Ambil HPHT (Hari Pertama Haid Terakhir) dari penyimpanan atau default 4 minggu lalu
        val defaultHpht = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -28) }.timeInMillis
        var hphtMillis = prefs.getLong("hpht_millis", prefs.getLong("last_period_millis", defaultHpht))

        // Saat layar Mode Kehamilan dibuka dari Profil, otomatis aktifkan mode kehamilan
        prefs.edit()
            .putBoolean("pregnancy_mode_enabled", true)
            .putLong("hpht_millis", hphtMillis)
            .apply()

        val btnBack = findViewById<TextView>(R.id.btnBackHamil)
        val btnKembaliHaid = findViewById<Button>(R.id.btnKembaliModeHaid)

        fun updateInfoKehamilan() {
            val today = Calendar.getInstance().timeInMillis
            val diffDays = ((today - hphtMillis) / (1000 * 60 * 60 * 24)).toInt().coerceAtLeast(0)
            val weeks = diffDays / 7
            val days = diffDays % 7

            val hplCal = Calendar.getInstance().apply {
                timeInMillis = hphtMillis
                add(Calendar.DAY_OF_YEAR, 280) // Rumus Naegele: HPHT + 280 hari
            }

            Toast.makeText(
                this,
                "Mode Kehamilan Aktif • Usia $weeks minggu $days hari • HPL: ${dateFmt.format(hplCal.time)}",
                Toast.LENGTH_LONG
            ).show()
        }

        updateInfoKehamilan()

        // Ketuk judul/area layar jika ingin menyesuaikan tanggal HPHT (Hari Pertama Haid Terakhir)
        btnBack.setOnLongClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = hphtMillis }
            DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    val chosen = Calendar.getInstance().apply { set(year, month, dayOfMonth, 0, 0, 0) }
                    hphtMillis = chosen.timeInMillis
                    prefs.edit().putLong("hpht_millis", hphtMillis).apply()
                    updateInfoKehamilan()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
            true
        }

        // Kembali tanpa mematikan Mode Kehamilan (Beranda akan menampilkan Usia Kehamilan & HPL)
        btnBack.setOnClickListener {
            finish()
        }

        // Tombol "Kembali ke Mode Haid" -> Matikan Mode Kehamilan dan kembali melacak siklus normal
        btnKembaliHaid.setOnClickListener {
            prefs.edit().putBoolean("pregnancy_mode_enabled", false).apply()
            Toast.makeText(this, "Kembali ke pelacakan siklus haid normal", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}