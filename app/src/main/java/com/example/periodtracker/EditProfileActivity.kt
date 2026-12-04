package com.example.periodtracker

import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class EditProfileActivity : AppCompatActivity() {
    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { findViewById<ImageView>(R.id.ivEditProfilFoto).setImageURI(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit_profile)

        findViewById<TextView>(R.id.btnBackEditProfil).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnPilihDariGaleri).setOnClickListener { galleryLauncher.launch("image/*") }

        findViewById<Button>(R.id.btnSimpanProfil).setOnClickListener {
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@setOnClickListener
            val nama = findViewById<EditText>(R.id.etEditNama).text.toString().ifEmpty { "Sinta Rahayu" }
            val siklus = findViewById<EditText>(R.id.etEditPanjangSiklus).text.toString().toIntOrNull() ?: 26

            FirebaseFirestore.getInstance().collection("users").document(uid)
                .update(mapOf("nama" to nama, "panjangSiklus" to siklus))
                .addOnSuccessListener {
                    Toast.makeText(this, "Profil diperbarui!", Toast.LENGTH_SHORT).show()
                    finish()
                }
        }
    }
}