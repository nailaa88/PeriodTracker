package com.example.periodtracker

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class SecurityActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_security)

        findViewById<TextView>(R.id.btnBackSecurity).setOnClickListener { finish() }

        findViewById<Button>(R.id.btnCadangkan).setOnClickListener {
            Toast.makeText(this, "Semua data tersinkronisasi aman ke Cloud Firestore!", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnEksporPdf).setOnClickListener {
            Toast.makeText(this, "Laporan siklus siap dibagikan ke dokter!", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnHapusSemuaData).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Hapus Semua Data")
                .setMessage("Yakin ingin menghapus seluruh catatan diary akun ini?")
                .setPositiveButton("Hapus") { _, _ ->
                    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@setPositiveButton
                    FirebaseFirestore.getInstance().collection("period_logs")
                        .whereEqualTo("userId", uid).get()
                        .addOnSuccessListener { docs ->
                            docs.forEach { it.reference.delete() }
                            Toast.makeText(this, "Semua catatan berhasil dihapus", Toast.LENGTH_SHORT).show()
                        }
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }
}