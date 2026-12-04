package com.example.periodtracker

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        val auth = FirebaseAuth.getInstance()
        val etEmail = findViewById<EditText>(R.id.etEmail)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val tvKeDaftar = findViewById<TextView>(R.id.tvKeDaftar)
        val tvLupaSandi = findViewById<TextView>(R.id.tvLupaSandi)
        val progressBar = findViewById<ProgressBar>(R.id.progressBar)

        btnLogin.setOnClickListener {
            val raw = etEmail.text.toString().trim()
            val sandiAsli = etPassword.text.toString().trim()

            if (raw.isEmpty() || sandiAsli.isEmpty()) {
                Toast.makeText(this, "Masukkan email/No. HP dan kata sandi", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val emailUntukAuth = if (raw.contains("@")) raw else "$raw@periodtracker.app"
            progressBar.visibility = View.VISIBLE
            btnLogin.isEnabled = false

            auth.signInWithEmailAndPassword(emailUntukAuth, sandiAsli)
                .addOnSuccessListener {
                    progressBar.visibility = View.GONE
                    getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("isLoggedIn", true)
                        .apply()

                    val intent = Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                }
                .addOnFailureListener { e ->
                    progressBar.visibility = View.GONE
                    btnLogin.isEnabled = true
                    Toast.makeText(this, "Gagal masuk: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
        }

        tvLupaSandi.setOnClickListener {
            val raw = etEmail.text.toString().trim()
            if (raw.isEmpty() || !raw.contains("@")) {
                Toast.makeText(this, "Ketik alamat email terlebih dahulu untuk reset sandi", Toast.LENGTH_SHORT).show()
            } else {
                auth.sendPasswordResetEmail(raw)
                    .addOnSuccessListener {
                        Toast.makeText(this, "Link reset kata sandi dikirim ke $raw", Toast.LENGTH_LONG).show()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Gagal mengirim reset: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                    }
            }
        }

        tvKeDaftar.setOnClickListener {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
        }
    }
}