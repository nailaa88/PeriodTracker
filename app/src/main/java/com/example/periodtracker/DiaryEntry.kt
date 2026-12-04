package com.example.periodtracker

data class DiaryEntry(
    var id: String = "",
    val userId: String = "",
    val tanggal: String = "",
    val mood: String = "",
    val gejala: String = "",
    val aliran: String = "",
    val catatan: String = ""
)