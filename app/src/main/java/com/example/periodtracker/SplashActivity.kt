package com.example.periodtracker

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale
import java.util.Locale.US
import kotlin.math.hypot

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        val isDark = prefs.getBoolean("dark_mode_enabled", false)
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
            if (isDark) androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
            else androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO
        )

        val currentUser = FirebaseAuth.getInstance().currentUser
        val isLoggedIn = currentUser != null || prefs.getBoolean("isLoggedIn", false)

        // 1. Jika belum pernah daftar / masuk -> buka halaman Pilih Mazhab (Onboarding)
        if (!isLoggedIn) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        // 2. Sinkronkan data profil dari Firestore (jika ada)
        currentUser?.uid?.let { uid ->
            FirebaseFirestore.getInstance().collection("users").document(uid).get()
                .addOnSuccessListener { doc ->
                    if (doc.exists()) {
                        val editor = prefs.edit()
                        doc.getString("namaPanggilan")?.let { editor.putString("namaPanggilan", it) }
                        doc.getString("namaMazhab")?.let { editor.putString("namaMazhab", it) }
                        doc.getLong("maksHaidMazhab")?.let { editor.putInt("maksHaidMazhab", it.toInt()) }
                        doc.getLong("minSuciMazhab")?.let { editor.putInt("minSuciMazhab", it.toInt()) }
                        editor.apply()
                    }
                }
        }

        // 3. Cek Kunci Aplikasi (mendukung key "app_lock_secret" dari ProfileFragment maupun fallback "app_lock_code")
        val lockEnabled = prefs.getBoolean("app_lock_enabled", false)
        val savedLockCode = prefs.getString("app_lock_secret", null)
            ?.takeIf { it.isNotEmpty() }
            ?: (prefs.getString("app_lock_code", "") ?: "")
        val lockType = prefs.getString("app_lock_type", "pattern") ?: "pattern"

        if (lockEnabled && savedLockCode.isNotEmpty()) {
            tampilkanLayarKunciAplikasi(lockType, savedLockCode)
        } else {
            tampilkanLayarTungguSebentar()
        }
    }

    private fun tampilkanLayarTungguSebentar() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(this@SplashActivity, R.color.bg_cream))
            setPadding(48, 48, 48, 48)
        }

        val badge = TextView(this).apply {
            text = "🌙"
            textSize = 44f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(ContextCompat.getColor(this@SplashActivity, R.color.primary_berry))
                cornerRadius = 120f
            }
            layoutParams = LinearLayout.LayoutParams(190, 190).apply { bottomMargin = 32 }
        }

        val tvAppName = TextView(this).apply {
            text = "Kenali Siklusmu"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@SplashActivity, R.color.text_main))
        }

        val progress = ProgressBar(this).apply {
            layoutParams = LinearLayout.LayoutParams(90, 90).apply { topMargin = 36 }
        }

        val tvWait = TextView(this).apply {
            text = "Tunggu sebentar..."
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@SplashActivity, R.color.text_muted))
            setPadding(0, 14, 0, 0)
        }

        root.addView(badge)
        root.addView(tvAppName)
        root.addView(progress)
        root.addView(tvWait)
        setContentView(root)

        Handler(Looper.getMainLooper()).postDelayed({
            bukaBerandaUtama()
        }, 1000)
    }

    private fun tampilkanLayarKunciAplikasi(lockType: String, correctCode: String) {
        val typeNormalized = lockType.lowercase(US)
        val labelJenis = when (typeNormalized) {
            "pattern", "pola" -> "Pola Titik"
            "pin" -> "PIN Angka"
            else -> "Kata Sandi"
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(this@SplashActivity, R.color.bg_cream))
            setPadding(64, 64, 64, 64)
        }

        val tvIcon = TextView(this).apply {
            text = "🔒"
            textSize = 42f
            gravity = Gravity.CENTER
        }

        val tvTitle = TextView(this).apply {
            text = "Aplikasi Terkunci"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@SplashActivity, R.color.text_main))
            setPadding(0, 16, 0, 8)
        }

        val tvSubtitle = TextView(this).apply {
            text = if (typeNormalized == "pattern" || typeNormalized == "pola") {
                "Hubungkan titik Pola yang sudah kamu atur di Profil"
            } else {
                "Masukkan $labelJenis yang sudah kamu atur di Profil"
            }
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@SplashActivity, R.color.text_muted))
            setPadding(0, 0, 0, 32)
        }

        root.addView(tvIcon)
        root.addView(tvTitle)
        root.addView(tvSubtitle)

        if (typeNormalized == "pattern" || typeNormalized == "pola") {
            // Mode Pola 3x3 Interaktif (langsung terbuka begitu pola cocok)
            val tvStatusPola = TextView(this).apply {
                text = "Tarik garis menghubungkan titik pola"
                textSize = 13f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@SplashActivity, R.color.primary_berry))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 20 }
            }

            val patternGrid = SplashPatternView(this) { drawnCode ->
                if (drawnCode == correctCode) {
                    tvStatusPola.text = "✓ Pola cocok! Membuka aplikasi..."
                    bukaBerandaUtama()
                } else {
                    tvStatusPola.text = "✕ Pola salah, silakan coba lagi"
                    Toast.makeText(this, "Pola tidak cocok!", Toast.LENGTH_SHORT).show()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(620, 620)
            }

            root.addView(tvStatusPola)
            root.addView(patternGrid)
        } else {
            // Mode PIN Angka atau Kata Sandi
            val etCode = EditText(this).apply {
                hint = if (typeNormalized == "pin") "Masukkan PIN Angka" else "Masukkan Kata Sandi"
                gravity = Gravity.CENTER
                textSize = 18f
                setTextColor(Color.parseColor("#2B1B24"))
                inputType = if (typeNormalized == "pin") {
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                setPadding(36, 28, 36, 28)
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    setStroke(3, ContextCompat.getColor(this@SplashActivity, R.color.primary_berry))
                    cornerRadius = 32f
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 28 }
            }

            val btnBuka = Button(this).apply {
                text = "Buka Aplikasi"
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                background = GradientDrawable().apply {
                    setColor(ContextCompat.getColor(this@SplashActivity, R.color.primary_berry))
                    cornerRadius = 40f
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    130
                )
            }

            btnBuka.setOnClickListener {
                val input = etCode.text.toString().trim()
                if (input == correctCode) {
                    bukaBerandaUtama()
                } else {
                    etCode.error = "$labelJenis salah, coba lagi"
                    Toast.makeText(this, "$labelJenis tidak cocok!", Toast.LENGTH_SHORT).show()
                }
            }

            root.addView(etCode)
            root.addView(btnBuka)
        }

        setContentView(root)
    }

    private fun bukaBerandaUtama() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    // KOMPONEN POLA 3x3 INTERAKTIF UNTUK LAYAR KUNCI
    private class SplashPatternView(
        context: Context,
        private val onPatternCompleted: (String) -> Unit
    ) : View(context) {
        private val selectedNodes = mutableListOf<Int>()
        private var currentTouchX = -1f
        private var currentTouchY = -1f
        private var isDrawing = false

        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D81B60")
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8BBD0")
            style = Paint.Style.FILL
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EC407A")
            strokeWidth = 14f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private fun getNodeCenter(index: Int): Pair<Float, Float> {
            val row = index / 3
            val col = index % 3
            val cellW = width / 3f
            val cellH = height / 3f
            return Pair(col * cellW + cellW / 2f, row * cellH + cellH / 2f)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (selectedNodes.isNotEmpty()) {
                val path = Path()
                val (startX, startY) = getNodeCenter(selectedNodes.first())
                path.moveTo(startX, startY)
                for (i in 1 until selectedNodes.size) {
                    val (nx, ny) = getNodeCenter(selectedNodes[i])
                    path.lineTo(nx, ny)
                }
                if (isDrawing && currentTouchX >= 0f) {
                    path.lineTo(currentTouchX, currentTouchY)
                }
                canvas.drawPath(path, linePaint)
            }
            for (i in 0 until 9) {
                val (cx, cy) = getNodeCenter(i)
                val isSel = selectedNodes.contains(i)
                canvas.drawCircle(cx, cy, if (isSel) 42f else 28f, ringPaint)
                canvas.drawCircle(cx, cy, if (isSel) 20f else 13f, dotPaint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    selectedNodes.clear()
                    isDrawing = true
                    currentTouchX = event.x
                    currentTouchY = event.y
                    checkHitNode(event.x, event.y)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    currentTouchX = event.x
                    currentTouchY = event.y
                    checkHitNode(event.x, event.y)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    isDrawing = false
                    invalidate()
                    if (selectedNodes.isNotEmpty()) {
                        onPatternCompleted(selectedNodes.joinToString(""))
                    }
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun checkHitNode(x: Float, y: Float) {
            for (i in 0 until 9) {
                if (!selectedNodes.contains(i)) {
                    val (cx, cy) = getNodeCenter(i)
                    if (hypot(x - cx, y - cy) <= 72f) {
                        selectedNodes.add(i)
                    }
                }
            }
        }
    }
}