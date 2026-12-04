package com.example.periodtracker

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class PantauAdapter(
    private var list: List<DiaryEntry>,
    private val onDetailClick: (DiaryEntry) -> Unit,
    private val onEditClick: (DiaryEntry) -> Unit,
    private val onDeleteClick: (DiaryEntry) -> Unit
) : RecyclerView.Adapter<PantauAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTanggal: TextView = view.findViewById(R.id.tvPantauItemTanggal)
        val tvAliran: TextView = view.findViewById(R.id.tvPantauItemAliran)
        val tvGejala: TextView = view.findViewById(R.id.tvPantauItemGejala)
        val tvCatatan: TextView = view.findViewById(R.id.tvPantauItemCatatan)
        val btnEdit: TextView = view.findViewById(R.id.btnPantauEdit)
        val btnHapus: TextView = view.findViewById(R.id.btnPantauHapus)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pantau_log, parent, false)
        return ViewHolder(v)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = list[position]
        holder.tvTanggal.text = item.tanggal
        holder.tvAliran.text = item.aliran
        holder.tvGejala.text = "Keluhan: ${item.gejala} • Mood: ${item.mood}"
        holder.tvCatatan.text = if (item.catatan.isBlank()) "Tidak ada catatan tambahan" else item.catatan

        holder.itemView.setOnClickListener { onDetailClick(item) }
        holder.btnEdit.setOnClickListener { onEditClick(item) }
        holder.btnHapus.setOnClickListener { onDeleteClick(item) }
    }

    override fun getItemCount(): Int = list.size

    fun updateData(newList: List<DiaryEntry>) {
        list = newList
        notifyDataSetChanged()
    }
}