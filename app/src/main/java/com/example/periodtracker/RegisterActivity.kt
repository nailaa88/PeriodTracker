package com.example.periodtracker

import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class RegisterActivity : AppCompatActivity() {

    private var selectedPhotoUri: Uri? = null

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                selectedPhotoUri = uri
                findViewById<ImageView>(R.id.ivFotoProfilReg).setImageURI(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        val prefs = getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        val auth = FirebaseAuth.getInstance()
        val db = FirebaseFirestore.getInstance()

        val etNama = findViewById<EditText>(R.id.etNamaReg)
        val etEmail = findViewById<EditText>(R.id.etEmailReg)
        val etPassword = findViewById<EditText>(R.id.etPasswordReg)
        val etLastPeriod = findViewById<EditText>(R.id.etLastPeriodReg)
        val btnBuatAkun = findViewById<Button>(R.id.btnBuatAkun)

        findViewById<View>(R.id.btnPilihFotoReg).setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        findViewById<TextView>(R.id.tvKeLogin).setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        // Pemilih Tanggal Hari Pertama Haid Terakhir
        etLastPeriod.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    val chosen = Calendar.getInstance().apply { set(year, month, dayOfMonth) }
                    val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
                    etLastPeriod.setText(fmt.format(chosen.time))
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        btnBuatAkun.setOnClickListener {
            val nama = etNama.text.toString().trim()
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString()
            val lastPeriodStr = etLastPeriod.text.toString().trim()

            // 1. Validasi Nama
            if (nama.isEmpty()) {
                etNama.error = "Nama panggilan wajib diisi"
                etNama.requestFocus()
                return@setOnClickListener
            }

            // 2. Validasi Email Asli (wajib format email valid, bukan teks asal)
            if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                etEmail.error = "Masukkan alamat email asli yang valid (contoh: nama@gmail.com)"
                etEmail.requestFocus()
                return@setOnClickListener
            }

            // 3. Validasi Sandi Kuat (tolak sandi asalan seperti 123456 / aaaaaa)
            val weakPasswords = setOf("123456", "12345678", "password", "qwerty", "111111", "abcdef")
            val hasLetter = password.any { it.isLetter() }
            val hasDigit = password.any { it.isDigit() }
            if (password.length < 8 || !hasLetter || !hasDigit || weakPasswords.contains(password.lowercase())) {
                etPassword.error = "Gunakan minimal 8 karakter dengan kombinasi huruf dan angka (jangan sandi asalan)"
                etPassword.requestFocus()
                return@setOnClickListener
            }

            btnBuatAkun.isEnabled = false
            btnBuatAkun.text = "Mendaftarkan & mengirim verifikasi..."

            auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener { result ->
                    val user = result.user
                    val uid = user?.uid ?: ""

                    // Kirim tautan verifikasi ke kotak masuk email asli pengguna
                    user?.sendEmailVerification()

                    // Simpan data awal profil & siklus ke SharedPreferences + Firestore
                    val mazhabNama = prefs.getString("namaMazhab", "Syafi'i") ?: "Syafi'i"
                    val maksHaid = prefs.getInt("maksHaidMazhab", 15)
                    val minSuci = prefs.getInt("minSuciMazhab", 15)

                    val editor = prefs.edit()
                        .putBoolean("isLoggedIn", true)
                        .putString("namaPanggilan", nama)
                        .putString("userEmail", email)
                        .putString("tujuanUtama", "Catat haid")
                        .putString("lastPeriodStart", lastPeriodStr)

                    selectedPhotoUri?.let { editor.putString("profile_photo_uri", it.toString()) }
                    editor.apply()

                    if (uid.isNotEmpty()) {
                        val userData = hashMapOf(
                            "namaPanggilan" to nama,
                            "email" to email,
                            "tujuan" to "Catat haid",
                            "lastPeriodStart" to lastPeriodStr,
                            "namaMazhab" to mazhabNama,
                            "maksHaidMazhab" to maksHaid,
                            "minSuciMazhab" to minSuci
                        )
                        db.collection("users").document(uid).set(userData)
                    }

                    AlertDialog.Builder(this)
                        .setTitle("Verifikasi Email Terkirim ✉️")
                        .setMessage(
                            "Akun berhasil dibuat! Kami telah mengirimkan tautan verifikasi ke $email.\n\n" +
                                    "Silakan buka kotak masuk emailmu untuk memverifikasi akun, lalu lanjutkan ke Beranda."
                        )
                        .setCancelable(false)
                        .setPositiveButton("Lanjut ke Beranda") { _, _ ->
                            startActivity(Intent(this, MainActivity::class.java))
                            finish()
                        }
                        .show()
                }
                .addOnFailureListener { e ->
                    btnBuatAkun.isEnabled = true
                    btnBuatAkun.text = "Buat akun"
                    Toast.makeText(
                        this,
                        "Gagal membuat akun: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }
}