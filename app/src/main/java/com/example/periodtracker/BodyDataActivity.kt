package com.example.periodtracker

import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class BodyDataActivity : AppCompatActivity() {
    private var lendir = "Lengket"
    private var ovulasi = "Belum tes"
    private var obat = "Vitamin"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_body_data)

        findViewById<TextView>(R.id.btnBackBody).setOnClickListener { finish() }

        addChips(findViewById(R.id.layoutLendirChips), listOf("Kering", "Lengket", "Krim")) { lendir = it }
        addChips(findViewById(R.id.layoutOvulasiChips), listOf("Belum tes", "Negatif", "Positif")) { ovulasi = it }
        addChips(findViewById(R.id.layoutObatChips), listOf("Pil KB", "Vitamin", "Pereda nyeri")) { obat = it }

        findViewById<Button>(R.id.btnSimpanDataTubuh).setOnClickListener {
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@setOnClickListener
            val data = hashMapOf(
                "userId" to uid,
                "suhu" to findViewById<EditText>(R.id.etSuhuBasal).text.toString().ifEmpty { "36.4" },
                "berat" to findViewById<EditText>(R.id.etBeratBadan).text.toString().ifEmpty { "52.5" },
                "lendir" to lendir,
                "ovulasi" to ovulasi,
                "obat" to obat
            )
            FirebaseFirestore.getInstance().collection("body_data").add(data).addOnSuccessListener {
                Toast.makeText(this, "Data tubuh tersimpan!", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun addChips(container: LinearLayout, list: List<String>, onSelect: (String) -> Unit) {
        val views = mutableListOf<TextView>()
        list.forEachIndexed { idx, txt ->
            val tv = TextView(this).apply {
                text = txt
                setPadding(32, 18, 32, 18)
                setBackgroundResource(if (idx == 0) R.drawable.bg_pill_selected else R.drawable.bg_pill_unselected)
                setTextColor(ContextCompat.getColor(context, if (idx == 0) R.color.card_white else R.color.text_main))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = 12 }
            }
            tv.setOnClickListener {
                onSelect(txt)
                views.forEach {
                    it.setBackgroundResource(R.drawable.bg_pill_unselected)
                    it.setTextColor(ContextCompat.getColor(this, R.color.text_main))
                }
                tv.setBackgroundResource(R.drawable.bg_pill_selected)
                tv.setTextColor(ContextCompat.getColor(this, R.color.card_white))
            }
            views.add(tv)
            container.addView(tv)
        }
    }
}