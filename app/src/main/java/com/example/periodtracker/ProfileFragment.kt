package com.example.periodtracker

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfDocument
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

class ProfileFragment : Fragment() {

    private var previewAvatarInSheet: ImageView? = null
    private var previewInitialInSheet: TextView? = null
    private var pendingPhotoUriString: String? = null
    private var pendingRemovePhoto: Boolean = false
    private var tvPregnancySubStatus: TextView? = null

    private val requestNotifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Toast.makeText(requireContext(), "Izin notifikasi SMS/alarm aktif ✓", Toast.LENGTH_SHORT).show()
        }
    }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null && isAdded) {
            try {
                requireContext().contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            pendingPhotoUriString = uri.toString()
            pendingRemovePhoto = false
            previewAvatarInSheet?.apply {
                setImageURI(uri)
                visibility = View.VISIBLE
            }
            previewInitialInSheet?.visibility = View.GONE
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_profile, container, false)
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        val auth = FirebaseAuth.getInstance()
        val db = FirebaseFirestore.getInstance()
        val uid = auth.currentUser?.uid

        // Pastikan izin notifikasi Android 13+ diminta agar muncul gaya SMS di bilah atas HP
        ensureNotificationPermission()

        // 1. Info Profil & 3 Kotak Statistik Sinkron Kalender
        refreshProfileHeader(view, prefs)
        syncCycleStatsFromCalendar(view, prefs, uid, db)

        // 2. Ubah Profil (Tambah Foto, Hapus Foto, Edit Nama)
        view.findViewById<Button>(R.id.btnUbahProfil).setOnClickListener {
            showEditProfileBottomSheet(view, prefs, uid, db)
        }

        // 3. Ganti Akun
        view.findViewById<Button>(R.id.btnGantiAkun).setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Beralih ke Akun Lain")
                .setMessage("Kamu akan keluar dari akun saat ini untuk masuk atau mendaftar dengan akun lain. Lanjutkan?")
                .setPositiveButton("Ya, Beralih") { _, _ ->
                    auth.signOut()
                    startActivity(Intent(requireContext(), LoginActivity::class.java))
                    requireActivity().finish()
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        // 4. Gaya Pemberitahuan Notifikasi (Gaya SMS Pop-up / Alarm Dering / Senyap) & Jadwal Alarm
        setupPengingatAndNotifStyle(view, prefs)

        // 5. Mode Gelap (Dark Mode)
        val swDarkMode = view.findViewById<SwitchMaterial>(R.id.swDarkMode)
        val tvStatusDark = view.findViewById<TextView>(R.id.tvStatusDarkMode)
        val isDark = prefs.getBoolean("dark_mode_enabled", false)
        swDarkMode.isChecked = isDark
        tvStatusDark.text = if (isDark) "Aktif • Tema gelap sedang digunakan" else "Nonaktif • Tema terang lembut"

        swDarkMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("dark_mode_enabled", isChecked).apply()
            tvStatusDark.text = if (isChecked) "Aktif • Tema gelap sedang digunakan" else "Nonaktif • Tema terang lembut"
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        // 5B. Sisipkan Kartu Tombol Mode Kehamilan & HPL di Profil (otomatis tanpa ubah XML)
        injectPregnancyModeCard(view, prefs)

        // 6. Artikel Edukasi Siklus & PMS
        view.findViewById<View>(R.id.cardArtikelEdukasi).setOnClickListener {
            showEdukasiBottomSheet()
        }

        // 7. Ekspor PDF Lengkap Desain Medis Rapi
        view.findViewById<Button>(R.id.btnEksporPdf).setOnClickListener {
            showExportPdfOptionsBottomSheet(prefs, uid, db)
        }

        // 8. Reset Data dengan Dialog Konfirmasi
        view.findViewById<Button>(R.id.btnResetData).setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("⚠️ Reset Semua Data?")
                .setMessage("Apakah kamu yakin ingin mereset semua data catatan siklus, suhu, berat badan, dan utang puasa? Tindakan ini tidak dapat dibatalkan.")
                .setPositiveButton("Ya, Reset Data") { _, _ ->
                    prefs.edit()
                        .remove("markedPeriodDates")
                        .remove("suhu_terakhir")
                        .remove("berat_terakhir")
                        .putBoolean("pregnancy_mode_enabled", false)
                        .putInt("utang_puasa_total", 0)
                        .putInt("utang_puasa_sisa", 0)
                        .apply()
                    if (uid != null) {
                        db.collection("users").document(uid).set(
                            hashMapOf(
                                "markedPeriodDates" to emptyList<String>(),
                                "suhuTerakhir" to "Belum tercatat",
                                "beratTerakhir" to "Belum tercatat"
                            ),
                            SetOptions.merge()
                        )
                    }
                    updatePregnancyCardStatus(prefs)
                    syncCycleStatsFromCalendar(view, prefs, uid, db)
                    Toast.makeText(requireContext(), "Semua data berhasil direset ✓", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        // 9. Atur Kunci Aplikasi (Pola 3x3, PIN, Kata Sandi)
        updateLockStatusLabel(view, prefs)
        view.findViewById<Button>(R.id.btnAturKunci).setOnClickListener {
            showAturKunciBottomSheet(view, prefs)
        }

        // 10. Keluar Akun
        view.findViewById<Button>(R.id.btnLogout).setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Keluar Akun")
                .setMessage("Yakin ingin keluar dari akunmu?")
                .setPositiveButton("Keluar") { _, _ ->
                    auth.signOut()
                    startActivity(Intent(requireContext(), LoginActivity::class.java))
                    requireActivity().finish()
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        return view
    }

    override fun onResume() {
        super.onResume()
        val prefs = requireContext().getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        updatePregnancyCardStatus(prefs)
        view?.let {
            refreshProfileHeader(it, prefs)
            syncCycleStatsFromCalendar(it, prefs, uid, FirebaseFirestore.getInstance())
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // KARTU MODE KEHAMILAN & HPL DI HALAMAN PROFIL
    private fun injectPregnancyModeCard(root: View, prefs: android.content.SharedPreferences) {
        val cardArtikel = root.findViewById<View>(R.id.cardArtikelEdukasi) ?: return
        val parentLayout = cardArtikel.parent as? LinearLayout ?: return
        if (parentLayout.findViewWithTag<View>("card_pregnancy_mode_dynamic") != null) return

        val insertIndex = parentLayout.indexOfChild(cardArtikel).coerceAtLeast(0)
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val card = LinearLayout(requireContext()).apply {
            tag = "card_pregnancy_mode_dynamic"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                setColor(ContextCompat.getColor(requireContext(), R.color.card_white))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#F3DCE5"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
            setOnClickListener {
                startActivity(Intent(requireContext(), PregnancyModeActivity::class.java))
            }
        }

        val iconBox = TextView(requireContext()).apply {
            text = "🤰"
            textSize = 22f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FCE4EC"))
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                marginEnd = dp(14)
            }
        }

        val textCol = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvTitle = TextView(requireContext()).apply {
            text = "Mode Kehamilan & HPL"
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(requireContext(), R.color.text_main))
        }

        val tvSub = TextView(requireContext()).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#7A6570"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(3) }
        }
        tvPregnancySubStatus = tvSub

        val tvArrow = TextView(requireContext()).apply {
            text = "›"
            textSize = 22f
            setTextColor(Color.parseColor("#8A727E"))
            setPadding(dp(8), 0, dp(4), 0)
        }

        textCol.addView(tvTitle)
        textCol.addView(tvSub)
        card.addView(iconBox)
        card.addView(textCol)
        card.addView(tvArrow)

        parentLayout.addView(card, insertIndex)
        updatePregnancyCardStatus(prefs)
    }

    private fun updatePregnancyCardStatus(prefs: android.content.SharedPreferences) {
        val isPregnant = prefs.getBoolean("pregnancy_mode_enabled", false)
        tvPregnancySubStatus?.apply {
            if (isPregnant) {
                val hpht = prefs.getLong("hpht_millis", System.currentTimeMillis())
                val hplCal = Calendar.getInstance().apply {
                    timeInMillis = hpht
                    add(Calendar.DAY_OF_YEAR, 280)
                }
                val hplStr = SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).format(hplCal.time)
                text = "Aktif • Perkiraan lahir (HPL): $hplStr"
                setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
            } else {
                text = "Nonaktif • Pantau usia janin & perkiraan lahir saat telat/hamil"
                setTextColor(Color.parseColor("#7A6570"))
            }
        }
    }

    private fun refreshProfileHeader(root: View, prefs: android.content.SharedPreferences) {
        val user = FirebaseAuth.getInstance().currentUser
        val email = user?.email ?: "pengguna@email.com"
        val defaultName = email.substringBefore("@")
        val savedName = prefs.getString("user_display_name", defaultName) ?: defaultName
        val initial = savedName.firstOrNull()?.uppercaseChar()?.toString() ?: "F"

        root.findViewById<TextView>(R.id.tvProfileName).text = savedName
        root.findViewById<TextView>(R.id.tvProfileEmail).text = email
        root.findViewById<TextView>(R.id.tvAccountCardEmail).text = email
        root.findViewById<TextView>(R.id.tvAccountCardInitial).text = initial

        val tvInit = root.findViewById<TextView>(R.id.tvProfileInitial)
        val ivAvatar = root.findViewById<ImageView>(R.id.ivProfileAvatar)
        val photoUriStr = prefs.getString("user_photo_uri", null)

        if (!photoUriStr.isNullOrEmpty()) {
            try {
                ivAvatar.setImageURI(Uri.parse(photoUriStr))
                ivAvatar.visibility = View.VISIBLE
                tvInit.visibility = View.GONE
            } catch (_: Exception) {
                ivAvatar.visibility = View.GONE
                tvInit.visibility = View.VISIBLE
                tvInit.text = initial
            }
        } else {
            ivAvatar.visibility = View.GONE
            tvInit.visibility = View.VISIBLE
            tvInit.text = initial
        }
    }

    // SINKRONISASI 3 KOTAK STATISTIK DENGAN KALENDER
    private fun syncCycleStatsFromCalendar(
        root: View,
        prefs: android.content.SharedPreferences,
        uid: String?,
        db: FirebaseFirestore
    ) {
        fun updateBoxes(siklus: Int, haid: Int, markedSet: Set<String>) {
            root.findViewById<TextView>(R.id.tvStatSiklus).text = siklus.toString()
            root.findViewById<TextView>(R.id.tvStatHaid).text = haid.toString()

            val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val today = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val todayKey = isoFmt.format(today.time)
            val tvStatusHariIni = root.findViewById<TextView>(R.id.tvStatHariIni)

            if (markedSet.contains(todayKey)) {
                var haidKe = 1
                val temp = today.clone() as Calendar
                while (true) {
                    temp.add(Calendar.DAY_OF_MONTH, -1)
                    if (markedSet.contains(isoFmt.format(temp.time))) haidKe++ else break
                }
                tvStatusHariIni.text = "Haid $haidKe"
            } else {
                val lastPeriodKeyBefore = markedSet.filter { it < todayKey }.maxOrNull()
                if (lastPeriodKeyBefore != null) {
                    val lastPeriodDate = isoFmt.parse(lastPeriodKeyBefore)
                    if (lastPeriodDate != null) {
                        val lastPeriodCal = Calendar.getInstance().apply {
                            time = lastPeriodDate
                            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                        }
                        val suciKe = ((today.timeInMillis - lastPeriodCal.timeInMillis) / (1000 * 60 * 60 * 24)).toInt().coerceAtLeast(1)
                        tvStatusHariIni.text = "Suci $suciKe"
                    } else {
                        tvStatusHariIni.text = "Suci 1"
                    }
                } else {
                    tvStatusHariIni.text = "Belum ada"
                }
            }
        }

        val localSiklus = prefs.getInt("panjangSiklus", 26)
        val localHaid = prefs.getInt("lamaHaid", 10)
        val localMarked = prefs.getStringSet("markedPeriodDates", emptySet()) ?: emptySet()
        updateBoxes(localSiklus, localHaid, localMarked)

        if (uid != null) {
            db.collection("users").document(uid).get().addOnSuccessListener { doc ->
                if (!isAdded) return@addOnSuccessListener
                val sDb = (doc.getLong("panjangSiklus") ?: localSiklus.toLong()).toInt()
                val hDb = (doc.getLong("lamaHaid") ?: localHaid.toLong()).toInt()
                val mDb = (doc.get("markedPeriodDates") as? List<*>)?.mapNotNull { it?.toString() }?.toSet() ?: localMarked
                updateBoxes(sDb, hDb, mDb)
            }
        }
    }

    // UBAH PROFIL (PILIH FOTO, HAPUS FOTO, EDIT NAMA)
    private fun showEditProfileBottomSheet(
        rootProfile: View,
        prefs: android.content.SharedPreferences,
        uid: String?,
        db: FirebaseFirestore
    ) {
        val dialog = BottomSheetDialog(requireContext())
        val container = createBottomSheetContainer()

        pendingPhotoUriString = prefs.getString("user_photo_uri", null)
        pendingRemovePhoto = false

        val title = TextView(requireContext()).apply {
            text = "✨ Ubah Profil"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2B1B24"))
        }

        val avatarFrame = FrameLayout(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(180, 180).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = 24
            }
        }

        val currentName = rootProfile.findViewById<TextView>(R.id.tvProfileName).text.toString()
        val tvInit = TextView(requireContext()).apply {
            text = currentName.firstOrNull()?.uppercaseChar()?.toString() ?: "F"
            textSize = 32f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FCE4EC"))
                shape = GradientDrawable.OVAL
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val ivPreview = ImageView(requireContext()).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            if (!pendingPhotoUriString.isNullOrEmpty()) {
                try {
                    setImageURI(Uri.parse(pendingPhotoUriString))
                    visibility = View.VISIBLE
                    tvInit.visibility = View.GONE
                } catch (_: Exception) {
                    visibility = View.GONE
                }
            } else {
                visibility = View.GONE
            }
        }

        previewAvatarInSheet = ivPreview
        previewInitialInSheet = tvInit
        avatarFrame.addView(tvInit)
        avatarFrame.addView(ivPreview)

        val photoBtnRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 20 }
        }

        val btnPilihFoto = Button(requireContext()).apply {
            text = "🖼️ Pilih Foto"
            textSize = 12f
            setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FCE4EC"))
            layoutParams = LinearLayout.LayoutParams(0, 110, 1f).apply { marginEnd = 10 }
            setOnClickListener { pickImageLauncher.launch("image/*") }
        }

        val btnHapusFoto = Button(requireContext()).apply {
            text = "🗑️ Hapus Foto"
            textSize = 12f
            setTextColor(Color.parseColor("#C62828"))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FFEBEE"))
            layoutParams = LinearLayout.LayoutParams(0, 110, 1f).apply { marginStart = 10 }
            setOnClickListener {
                pendingPhotoUriString = null
                pendingRemovePhoto = true
                ivPreview.visibility = View.GONE
                tvInit.visibility = View.VISIBLE
                Toast.makeText(requireContext(), "Foto profil dihapus", Toast.LENGTH_SHORT).show()
            }
        }

        photoBtnRow.addView(btnPilihFoto)
        photoBtnRow.addView(btnHapusFoto)

        val lblNama = TextView(requireContext()).apply {
            text = "Nama Panggilan"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2B1B24"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 24 }
        }

        val etNama = EditText(requireContext()).apply {
            setText(currentName)
            hint = "Masukkan nama panggilan"
            setTextColor(Color.parseColor("#2B1B24"))
            setBackgroundResource(R.drawable.bg_pill_unselected)
            setPadding(36, 26, 36, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }

        val btnSimpan = Button(requireContext()).apply {
            text = "Simpan Perubahan Profil"
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.primary_berry)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                128
            ).apply { topMargin = 32 }
            setOnClickListener {
                val namaBaru = etNama.text.toString().trim()
                if (namaBaru.isEmpty()) {
                    Toast.makeText(requireContext(), "Nama tidak boleh kosong", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val editor = prefs.edit().putString("user_display_name", namaBaru)
                if (pendingRemovePhoto) {
                    editor.remove("user_photo_uri")
                } else if (!pendingPhotoUriString.isNullOrEmpty()) {
                    editor.putString("user_photo_uri", pendingPhotoUriString)
                }
                editor.apply()

                if (uid != null) {
                    db.collection("users").document(uid)
                        .set(hashMapOf("nama" to namaBaru), SetOptions.merge())
                }
                refreshProfileHeader(rootProfile, prefs)
                Toast.makeText(requireContext(), "Profil diperbarui ✓", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }

        container.addView(title)
        container.addView(avatarFrame)
        container.addView(photoBtnRow)
        container.addView(lblNama)
        container.addView(etNama)
        container.addView(btnSimpan)
        dialog.setContentView(container)
        dialog.show()
    }

    // GAYA PEMBERITAHUAN NOTIFIKASI SMS / POP-UP / ALARM DERING HP
    private fun setupPengingatAndNotifStyle(root: View, prefs: android.content.SharedPreferences) {
        val tvGaya = root.findViewById<TextView>(R.id.tvStatusGayaNotif)
        val tvAktifCount = root.findViewById<TextView>(R.id.tvJumlahPengingatAktif)

        fun updateGayaLabel() {
            val mode = prefs.getString("notif_sound_mode", "popup") ?: "popup"
            tvGaya.text = when (mode) {
                "alarm" -> "Alarm berbunyi & suara dering"
                "popup" -> "Notifikasi pesan masuk (seperti SMS)"
                else -> "Notifikasi biasa (senyap)"
            }
        }
        updateGayaLabel()

        root.findViewById<View>(R.id.btnPilihGayaNotif).setOnClickListener {
            ensureNotificationPermission()
            val dialog = BottomSheetDialog(requireContext())
            val container = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(56, 28, 56, 48)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#FFFDFE"))
                    cornerRadii = floatArrayOf(64f, 64f, 64f, 64f, 0f, 0f, 0f, 0f)
                }
            }

            val handle = View(requireContext()).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E5DCE0"))
                    cornerRadius = 10f
                }
                layoutParams = LinearLayout.LayoutParams(90, 9).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = 32
                }
            }
            container.addView(handle)

            val title = TextView(requireContext()).apply {
                text = "Gaya Pemberitahuan"
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#2B1B24"))
            }
            val sub = TextView(requireContext()).apply {
                text = "Pilih cara pengingat muncul di layar atas HP seperti pesan masuk"
                textSize = 12.5f
                setTextColor(Color.parseColor("#8A727E"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 6; bottomMargin = 26 }
            }
            container.addView(title)
            container.addView(sub)

            val currentMode = prefs.getString("notif_sound_mode", "popup") ?: "popup"
            val options = listOf(
                Triple(
                    "popup",
                    "Notifikasi pesan masuk (seperti SMS)",
                    "Muncul mengambang di bilah atas HP dengan nada pesan"
                ),
                Triple(
                    "alarm",
                    "Alarm berbunyi & suara dering",
                    "Berbunyi nyaring seperti alarm dan bergetar"
                ),
                Triple(
                    "silent",
                    "Notifikasi biasa (senyap)",
                    "Hanya muncul di bilah status atas tanpa suara"
                )
            )

            options.forEachIndexed { index, (key, label, desc) ->
                val isSel = currentMode == key
                val row = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(4, 24, 4, 24)
                    setOnClickListener {
                        prefs.edit().putString("notif_sound_mode", key).apply()
                        updateGayaLabel()
                        triggerPreviewNotification(key)
                        dialog.dismiss()
                    }
                }

                val radioOuter = FrameLayout(requireContext()).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(
                            4,
                            if (isSel) ContextCompat.getColor(requireContext(), R.color.primary_berry)
                            else Color.parseColor("#CFC3C9")
                        )
                    }
                    layoutParams = LinearLayout.LayoutParams(42, 42).apply {
                        marginEnd = 28
                    }
                }
                if (isSel) {
                    val radioInner = View(requireContext()).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
                        }
                        layoutParams = FrameLayout.LayoutParams(22, 22, Gravity.CENTER)
                    }
                    radioOuter.addView(radioInner)
                }

                val textCol = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvL = TextView(requireContext()).apply {
                    text = label
                    textSize = 14.5f
                    setTypeface(null, if (isSel) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(
                        if (isSel) ContextCompat.getColor(requireContext(), R.color.primary_berry)
                        else Color.parseColor("#2B1B24")
                    )
                }
                val tvD = TextView(requireContext()).apply {
                    text = desc
                    textSize = 12f
                    setTextColor(Color.parseColor("#8A727E"))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 3 }
                }
                textCol.addView(tvL)
                textCol.addView(tvD)
                row.addView(radioOuter)
                row.addView(textCol)
                container.addView(row)

                if (index < options.lastIndex) {
                    val divider = View(requireContext()).apply {
                        setBackgroundColor(Color.parseColor("#F3ECEF"))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            2
                        ).apply { marginStart = 70 }
                    }
                    container.addView(divider)
                }
            }

            dialog.setContentView(container)
            dialog.show()
        }

        val switches = listOf(
            root.findViewById<SwitchMaterial>(R.id.swJamTenang) to "sw_jam_tenang",
            root.findViewById<SwitchMaterial>(R.id.swBawaPembalut) to "sw_bawa_pembalut",
            root.findViewById<SwitchMaterial>(R.id.swPersiapanHaid) to "sw_persiapan_haid",
            root.findViewById<SwitchMaterial>(R.id.swAirMinum) to "sw_air_minum",
            root.findViewById<SwitchMaterial>(R.id.swIstirahat) to "sw_istirahat",
            root.findViewById<SwitchMaterial>(R.id.swMasaSubur) to "sw_masa_subur"
        )

        fun updateCount() {
            val aktif = switches.count { it.first.isChecked }
            tvAktifCount.text = "$aktif aktif"
        }

        switches.forEach { (sw, key) ->
            sw.isChecked = prefs.getBoolean(key, true)
            sw.setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean(key, isChecked).apply()
                updateCount()
                if (isChecked) {
                    ensureNotificationPermission()
                    scheduleDailyPeriodAlarms(prefs)
                    if (key == "sw_bawa_pembalut" || key == "sw_persiapan_haid") {
                        val mode = prefs.getString("notif_sound_mode", "popup") ?: "popup"
                        triggerPreviewNotification(mode)
                    }
                }
            }
        }
        updateCount()
        scheduleDailyPeriodAlarms(prefs)
    }

    // JADWAL ALARM HARIAN SISTEM ANDROID (MUNCUL DI BILAH ATAS HP SEPERTI SMS)
    private fun scheduleDailyPeriodAlarms(prefs: android.content.SharedPreferences) {
        try {
            val ctx = requireContext()
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

            fun setAlarmAt(reqCode: Int, hour: Int, minute: Int, enabled: Boolean, title: String, msg: String) {
                val intent = Intent(ctx, MainActivity::class.java).apply {
                    putExtra("notif_title", title)
                    putExtra("notif_body", msg)
                }
                val pi = PendingIntent.getActivity(
                    ctx,
                    reqCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                if (!enabled) {
                    am.cancel(pi)
                    return
                }
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    if (timeInMillis <= System.currentTimeMillis()) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                am.setInexactRepeating(
                    AlarmManager.RTC_WAKEUP,
                    cal.timeInMillis,
                    AlarmManager.INTERVAL_DAY,
                    pi
                )
            }

            setAlarmAt(
                101, 7, 0,
                prefs.getBoolean("sw_bawa_pembalut", true),
                "Period Tracker • Pengingat Haid",
                "Jangan lupa bawa pembalut cadangan & ganti pembalut setiap 4 jam ya!"
            )
            setAlarmAt(
                102, 19, 0,
                prefs.getBoolean("sw_persiapan_haid", true),
                "Period Tracker • Persiapan Siklus",
                "Cek kalender siklusmu untuk persiapan haid & kebutuhan harian."
            )
            setAlarmAt(
                103, 21, 30,
                prefs.getBoolean("sw_istirahat", true),
                "Period Tracker • Waktu Istirahat",
                "Sudah pukul 21.30, waktunya istirahat agar ritme hormon tetap seimbang."
            )
        } catch (_: Exception) {
        }
    }

    // NOTIFIKASI GAYA SMS MASUK / ALARM DERING DI LAYAR ATAS HP
    private fun triggerPreviewNotification(mode: String) {
        try {
            val ctx = requireContext()
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "period_tracker_sms_v3_$mode"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val importance = when (mode) {
                    "alarm", "popup" -> NotificationManager.IMPORTANCE_HIGH
                    else -> NotificationManager.IMPORTANCE_LOW
                }
                val channel = NotificationChannel(
                    channelId,
                    "Pesan Pengingat Period Tracker",
                    importance
                ).apply {
                    description = "Notifikasi pengingat haid dan kesehatan siklus"
                    enableLights(true)
                    lightColor = Color.MAGENTA
                    enableVibration(mode != "silent")
                    vibrationPattern = longArrayOf(0, 350, 200, 350)

                    val soundUri = when (mode) {
                        "alarm" -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                        "popup" -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                        else -> null
                    }
                    if (soundUri != null) {
                        val audioAttr = AudioAttributes.Builder()
                            .setUsage(
                                if (mode == "alarm") AudioAttributes.USAGE_ALARM
                                else AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT
                            )
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                        setSound(soundUri, audioAttr)
                    } else {
                        setSound(null, null)
                    }
                }
                nm.createNotificationChannel(channel)
            }

            if (mode == "alarm") {
                val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val ringtone = RingtoneManager.getRingtone(ctx, alarmUri)
                ringtone?.play()
                view?.postDelayed({ try { ringtone?.stop() } catch (_: Exception) {} }, 2500)

                val vibrator = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(450, VibrationEffect.DEFAULT_AMPLITUDE))
                }
            }

            val openAppIntent = PendingIntent.getActivity(
                ctx,
                0,
                Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val bodyText = when (mode) {
                "alarm" -> "Alarm Haid Aktif! Jangan lupa bawa pembalut cadangan & pantau siklusmu hari ini."
                "popup" -> "Hai! Pengingat masa haid: jangan lupa siapkan pembalut & minum air putih yang cukup ya."
                else -> "Mode notifikasi senyap diaktifkan."
            }

            val notif = NotificationCompat.Builder(ctx, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle("Period Tracker")
                .setContentText(bodyText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setDefaults(if (mode == "silent") 0 else NotificationCompat.DEFAULT_ALL)
                .setPriority(if (mode == "silent") NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_MAX)
                .setContentIntent(openAppIntent)
                .setAutoCancel(true)
                .build()

            nm.notify(2026, notif)
        } catch (_: Exception) {
            Toast.makeText(requireContext(), "Gaya notifikasi disimpan ✓", Toast.LENGTH_SHORT).show()
        }
    }

    // ARTIKEL EDUKASI SIKLUS & PMS
    private fun showEdukasiBottomSheet() {
        val dialog = BottomSheetDialog(requireContext())
        val scroll = ScrollView(requireContext())
        val container = createBottomSheetContainer()

        val title = TextView(requireContext()).apply {
            text = "📖 Edukasi Siklus & Kesehatan PMS"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2B1B24"))
        }
        val sub = TextView(requireContext()).apply {
            text = "Pahami perubahan tubuhmu di setiap fase siklus menstruasi"
            textSize = 12f
            setTextColor(Color.parseColor("#6D5A64"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 4; bottomMargin = 20 }
        }
        container.addView(title)
        container.addView(sub)

        val articles = listOf(
            Pair(
                "1. Mengenal 4 Fase Siklus Menstruasi",
                "Siklus normal berlangsung 21–35 hari dan terbagi menjadi: Fase Menstruasi (peluruhan dinding rahim), Fase Folikuler (energi meningkat), Fase Ovulasi (masa paling subur), dan Fase Luteal (menjelang haid berikutnya)."
            ),
            Pair(
                "2. Mengapa Nyeri Haid & PMS Terjadi?",
                "Menjelang haid, hormon progesteron turun dan tubuh melepaskan prostaglandin yang memicu kontraksi ringan pada rahim. Ini wajar menyebabkan kram perut, sakit kepala, atau suasana hati lebih sensitif."
            ),
            Pair(
                "3. Cara Alami Meredakan Kram & Pegal",
                "Kompres hangat pada perut bagian bawah selama 15–20 menit, perbanyak minum air putih hangat, kurangi makanan terlalu asin/berkafein, dan lakukan peregangan ringan."
            ),
            Pair(
                "4. Kapan Harus Berkonsultasi ke Dokter?",
                "Segera periksa ke dokter jika haid berlangsung lebih dari 15 hari berturut-turut, mengganti pembalut setiap 1 jam karena darah sangat deras, atau telat haid lebih dari 30 hari."
            )
        )

        articles.forEach { (judul, isi) ->
            val card = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(30, 24, 30, 24)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#FFF8FA"))
                    cornerRadius = 26f
                    setStroke(2, Color.parseColor("#F8BBD0"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 14 }
            }
            val tvJ = TextView(requireContext()).apply {
                text = judul
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
            }
            val tvI = TextView(requireContext()).apply {
                text = isi
                textSize = 12f
                setLineSpacing(6f, 1.1f)
                setTextColor(Color.parseColor("#2B1B24"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 6 }
            }
            card.addView(tvJ)
            card.addView(tvI)
            container.addView(card)
        }

        scroll.addView(container)
        dialog.setContentView(scroll)
        dialog.show()
    }

    // EKSPOR PDF: PILIHAN PIL RINGKAS ATAU KETIK SENDIRI JUMLAH BULAN
    private fun showExportPdfOptionsBottomSheet(
        prefs: android.content.SharedPreferences,
        uid: String?,
        db: FirebaseFirestore
    ) {
        val dialog = BottomSheetDialog(requireContext())
        val container = createBottomSheetContainer()

        val title = TextView(requireContext()).apply {
            text = "📄 Ekspor Laporan PDF"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2B1B24"))
        }
        val sub = TextView(requireContext()).apply {
            text = "Pilih cepat atau ketik sendiri berapa bulan riwayat yang ingin diekspor (Beranda, Kalender, Perawatan & Pantau)"
            textSize = 12f
            setTextColor(Color.parseColor("#6D5A64"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6; bottomMargin = 20 }
        }
        container.addView(title)
        container.addView(sub)

        var isAllHistory = false

        val inputRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 14, 24, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FAF6F8"))
                cornerRadius = 32f
                setStroke(3, ContextCompat.getColor(requireContext(), R.color.primary_berry))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val etMonths = EditText(requireContext()).apply {
            setText("1")
            hint = "1"
            textSize = 22f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
            inputType = InputType.TYPE_CLASS_NUMBER
            background = null
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnMinus = TextView(requireContext()).apply {
            text = "−"
            textSize = 22f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FCE4EC"))
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(96, 96)
            setOnClickListener {
                isAllHistory = false
                val cur = etMonths.text.toString().toIntOrNull() ?: 1
                if (cur > 1) etMonths.setText((cur - 1).toString())
            }
        }

        val btnPlus = TextView(requireContext()).apply {
            text = "+"
            textSize = 22f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FCE4EC"))
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(96, 96)
            setOnClickListener {
                isAllHistory = false
                val cur = etMonths.text.toString().toIntOrNull() ?: 1
                if (cur < 60) etMonths.setText((cur + 1).toString())
            }
        }

        val tvUnitBulan = TextView(requireContext()).apply {
            text = "bulan terakhir"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#6D5A64"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 16 }
        }

        inputRow.addView(btnMinus)
        inputRow.addView(etMonths)
        inputRow.addView(tvUnitBulan)
        inputRow.addView(btnPlus)
        container.addView(inputRow)

        val lblCepat = TextView(requireContext()).apply {
            text = "Atau pilih cepat:"
            textSize = 12f
            setTextColor(Color.parseColor("#6D5A64"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 18; bottomMargin = 10 }
        }
        container.addView(lblCepat)

        val pillRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 4f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val presetList = listOf(
            1 to "1 Bln",
            3 to "3 Bln",
            6 to "6 Bln",
            0 to "Semua"
        )
        val pillViews = mutableListOf<Pair<Int, TextView>>()

        fun updatePillSelection(selectedVal: Int) {
            pillViews.forEach { (v, tv) ->
                val active = v == selectedVal
                tv.setBackgroundResource(if (active) R.drawable.bg_pill_selected else R.drawable.bg_pill_unselected)
                tv.setTextColor(if (active) Color.WHITE else Color.parseColor("#2B1B24"))
                tv.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
            }
        }

        presetList.forEach { (valBulan, labelPil) ->
            val tvPil = TextView(requireContext()).apply {
                text = labelPil
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(12, 20, 12, 20)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(6, 0, 6, 0)
                }
                setOnClickListener {
                    updatePillSelection(valBulan)
                    if (valBulan == 0) {
                        isAllHistory = true
                        etMonths.setText("")
                        etMonths.hint = "Semua"
                        tvUnitBulan.text = "semua riwayat"
                    } else {
                        isAllHistory = false
                        etMonths.setText(valBulan.toString())
                        etMonths.hint = "1"
                        tvUnitBulan.text = "bulan terakhir"
                    }
                }
            }
            pillViews.add(valBulan to tvPil)
            pillRow.addView(tvPil)
        }
        updatePillSelection(1)
        container.addView(pillRow)

        val btnMulaiEkspor = Button(requireContext()).apply {
            text = "📥 Buat & Simpan File PDF"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.primary_berry)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                128
            ).apply { topMargin = 28 }
            setOnClickListener {
                if (isAllHistory) {
                    dialog.dismiss()
                    generateCompletePdfReport(prefs, uid, db, 0, "Semua Riwayat Tercatat")
                } else {
                    val jumlahBulan = etMonths.text.toString().trim().toIntOrNull()
                    if (jumlahBulan == null || jumlahBulan < 1 || jumlahBulan > 60) {
                        Toast.makeText(requireContext(), "Masukkan angka antara 1 - 60 bulan", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    dialog.dismiss()
                    generateCompletePdfReport(prefs, uid, db, jumlahBulan, "$jumlahBulan Bulan Terakhir")
                }
            }
        }
        container.addView(btnMulaiEkspor)

        dialog.setContentView(container)
        dialog.show()
    }

    private fun generateCompletePdfReport(
        prefs: android.content.SharedPreferences,
        uid: String?,
        db: FirebaseFirestore,
        monthsFilter: Int,
        periodLabel: String
    ) {
        Toast.makeText(requireContext(), "Menyiapkan laporan PDF berdesain rapi...", Toast.LENGTH_SHORT).show()
        if (uid != null) {
            db.collection("period_logs")
                .whereEqualTo("userId", uid)
                .get()
                .addOnSuccessListener { snap ->
                    val logs = snap.documents.mapNotNull { it.toObject(DiaryEntry::class.java) }
                    writePdfToDownloads(prefs, logs, monthsFilter, periodLabel)
                }
                .addOnFailureListener {
                    writePdfToDownloads(prefs, emptyList(), monthsFilter, periodLabel)
                }
        } else {
            writePdfToDownloads(prefs, emptyList(), monthsFilter, periodLabel)
        }
    }

    // GENERATOR PDF DESAIN MEDIS ELEGAN, TERPISAH PER BULAN & PERIODE, TEKS PENUH (WORD-WRAP)
    private fun writePdfToDownloads(
        prefs: android.content.SharedPreferences,
        logs: List<DiaryEntry>,
        monthsFilter: Int,
        periodLabel: String
    ) {
        try {
            val pdfDoc = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val marginLeft = 42f
            val marginRight = 42f
            val contentWidth = pageWidth - marginLeft - marginRight

            var pageNum = 1
            var page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas

            val bannerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#AD1457")
                style = Paint.Style.FILL
            }
            val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFF8FA")
                style = Paint.Style.FILL
            }
            val cardAltFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F9F7FC")
                style = Paint.Style.FILL
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E9C4D4")
                style = Paint.Style.STROKE
                strokeWidth = 1.2f
            }
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#EFE4E9")
                strokeWidth = 1f
            }
            val titleWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 17f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FCE4EC")
                textSize = 10f
            }
            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#AD1457")
                textSize = 12.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val monthGroupPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#6A1B9A")
                textSize = 11f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val boldDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2B1B24")
                textSize = 10.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#3B2B33")
                textSize = 10f
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#75626C")
                textSize = 9.5f
            }

            fun drawFooter(c: Canvas, pNum: Int) {
                c.drawLine(marginLeft, pageHeight - 40f, pageWidth - marginRight, pageHeight - 40f, dividerPaint)
                c.drawText("Period Tracker • Laporan Kesehatan Siklus Menstruasi", marginLeft, pageHeight - 25f, mutedPaint)
                val pageStr = "Halaman $pNum"
                val w = mutedPaint.measureText(pageStr)
                c.drawText(pageStr, pageWidth - marginRight - w, pageHeight - 25f, mutedPaint)
            }

            var y = 36f

            fun checkNewPage(neededHeight: Float = 45f) {
                if (y + neededHeight > pageHeight - 55f) {
                    drawFooter(canvas, pageNum)
                    pdfDoc.finishPage(page)
                    pageNum++
                    page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                    canvas = page.canvas
                    y = 44f
                }
            }

            // Pembungkus baris otomatis agar teks panjang tidak terpotong di tepi kanan
            fun wrapTextLines(text: String, paint: Paint, maxWidth: Float): List<String> {
                val clean = text.replace("\n", " ").trim()
                if (clean.isEmpty()) return emptyList()
                val words = clean.split(" ")
                val lines = mutableListOf<String>()
                var currentLine = ""
                for (word in words) {
                    val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                    if (paint.measureText(candidate) <= maxWidth) {
                        currentLine = candidate
                    } else {
                        if (currentLine.isNotEmpty()) lines.add(currentLine)
                        currentLine = word
                    }
                }
                if (currentLine.isNotEmpty()) lines.add(currentLine)
                return lines
            }

            fun drawSectionHeader(titleText: String) {
                checkNewPage(36f)
                canvas.drawRoundRect(
                    RectF(marginLeft, y, pageWidth - marginRight, y + 24f),
                    8f, 8f, cardFill
                )
                canvas.drawRect(marginLeft, y, marginLeft + 4f, y + 24f, bannerFill)
                canvas.drawText(titleText, marginLeft + 14f, y + 16f, sectionPaint)
                y += 34f
            }

            // HEADER BANNER UTAMA
            val nama = prefs.getString("user_display_name", "Pengguna") ?: "Pengguna"
            val email = FirebaseAuth.getInstance().currentUser?.email ?: "-"
            val siklus = prefs.getInt("panjangSiklus", 26)
            val haid = prefs.getInt("lamaHaid", 10)
            val mazhab = prefs.getString("namaMazhab", "Syafi'i") ?: "Syafi'i"
            val suhu = prefs.getString("suhu_terakhir", "Belum tercatat") ?: "Belum tercatat"
            val berat = prefs.getString("berat_terakhir", "Belum tercatat") ?: "Belum tercatat"
            val sisaPuasa = prefs.getInt("utang_puasa_sisa", 0)
            val totalPuasa = prefs.getInt("utang_puasa_total", 0)
            val tanggalCetak = SimpleDateFormat("dd MMMM yyyy, HH:mm", Locale("id", "ID")).format(Date())

            canvas.drawRoundRect(
                RectF(marginLeft, y, pageWidth - marginRight, y + 68f),
                14f, 14f, bannerFill
            )
            canvas.drawText("LAPORAN KESEHATAN SIKLUS & MENSTRUASI", marginLeft + 18f, y + 27f, titleWhitePaint)
            canvas.drawText("Periode: $periodLabel   •   Dicetak: $tanggalCetak", marginLeft + 18f, y + 48f, subWhitePaint)
            y += 84f

            // BAGIAN 1: RINGKASAN PROFIL & SIKLUS (KARTU BERBINGKAI)
            drawSectionHeader("1. RINGKASAN PROFIL & METRIK SIKLUS")
            val boxTop1 = y
            canvas.drawRoundRect(
                RectF(marginLeft, boxTop1, pageWidth - marginRight, boxTop1 + 66f),
                10f, 10f, cardAltFill
            )
            canvas.drawRoundRect(
                RectF(marginLeft, boxTop1, pageWidth - marginRight, boxTop1 + 66f),
                10f, 10f, borderPaint
            )
            canvas.drawText("Nama Pengguna : $nama ($email)", marginLeft + 14f, boxTop1 + 20f, boldDarkPaint)
            canvas.drawText("Rata-rata Siklus : $siklus hari    |    Rata-rata Durasi Haid : $haid hari", marginLeft + 14f, boxTop1 + 38f, bodyPaint)
            val statusHariIni = view?.findViewById<TextView>(R.id.tvStatHariIni)?.text ?: "Suci"
            val statusHamil = if (prefs.getBoolean("pregnancy_mode_enabled", false)) "Mode Kehamilan Aktif" else "Pelacakan Siklus Normal"
            canvas.drawText("Status Fase Saat Ini : $statusHariIni ($statusHamil)", marginLeft + 14f, boxTop1 + 56f, mutedPaint)
            y = boxTop1 + 80f

            // BAGIAN 2: RIWAYAT PERIODE HAID (DIPISAH RAPI PER SIKLUS & BULAN)
            drawSectionHeader("2. RIWAYAT PERIODE HAID (TERPISAH PER SIKLUS)")
            val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val prettyDateFmt = SimpleDateFormat("d MMM yyyy", Locale("id", "ID"))
            val monthYearFmt = SimpleDateFormat("MMMM yyyy", Locale("id", "ID"))

            val cutoffCal = Calendar.getInstance().apply {
                if (monthsFilter > 0) add(Calendar.MONTH, -monthsFilter)
            }
            val cutoffStr = isoFmt.format(cutoffCal.time)
            val allMarked = (prefs.getStringSet("markedPeriodDates", emptySet()) ?: emptySet()).sorted()
            val filteredDates = if (monthsFilter > 0) allMarked.filter { it >= cutoffStr } else allMarked

            if (filteredDates.isEmpty()) {
                canvas.drawText("Belum ada tanggal haid yang ditandai pada rentang periode ini.", marginLeft + 10f, y, mutedPaint)
                y += 22f
            } else {
                // Kelompokkan tanggal berturut-turut menjadi masing-masing periode haid yang terpisah
                data class CyclePeriod(val startStr: String, val endStr: String, val days: List<String>)
                val periods = mutableListOf<CyclePeriod>()
                var idx = 0
                while (idx < filteredDates.size) {
                    val group = mutableListOf(filteredDates[idx])
                    while (idx + 1 < filteredDates.size) {
                        val d1 = isoFmt.parse(filteredDates[idx])
                        val d2 = isoFmt.parse(filteredDates[idx + 1])
                        if (d1 != null && d2 != null && ((d2.time - d1.time) / (1000 * 60 * 60 * 24)).toInt() == 1) {
                            group.add(filteredDates[idx + 1])
                            idx++
                        } else break
                    }
                    periods.add(CyclePeriod(group.first(), group.last(), group))
                    idx++
                }

                periods.forEachIndexed { pIdx, period ->
                    checkNewPage(56f)
                    val startDate = isoFmt.parse(period.startStr)
                    val endDate = isoFmt.parse(period.endStr)
                    val monthTitle = if (startDate != null) monthYearFmt.format(startDate).replaceFirstChar { it.uppercase() } else period.startStr.substring(0, 7)
                    val rangeStr = if (startDate != null && endDate != null) {
                        "${prettyDateFmt.format(startDate)} – ${prettyDateFmt.format(endDate)}"
                    } else "${period.startStr} s/d ${period.endStr}"

                    val gapInfo = if (pIdx > 0) {
                        val prevStart = isoFmt.parse(periods[pIdx - 1].startStr)
                        if (prevStart != null && startDate != null) {
                            val gapDays = ((startDate.time - prevStart.time) / (1000 * 60 * 60 * 24)).toInt()
                            "  •  Jarak dari siklus sebelumnya: $gapDays hari"
                        } else ""
                    } else "  •  Siklus awal tercatat"

                    val pCardTop = y
                    canvas.drawRoundRect(
                        RectF(marginLeft, pCardTop, pageWidth - marginRight, pCardTop + 44f),
                        8f, 8f, cardFill
                    )
                    canvas.drawRoundRect(
                        RectF(marginLeft, pCardTop, pageWidth - marginRight, pCardTop + 44f),
                        8f, 8f, borderPaint
                    )
                    canvas.drawText(
                        "Periode #${pIdx + 1} ($monthTitle): $rangeStr",
                        marginLeft + 12f,
                        pCardTop + 17f,
                        boldDarkPaint
                    )
                    canvas.drawText(
                        "Durasi: ${period.days.size} hari$gapInfo",
                        marginLeft + 12f,
                        pCardTop + 34f,
                        mutedPaint
                    )
                    y = pCardTop + 52f
                }
            }
            y += 6f

            // BAGIAN 3: DATA TUBUHKU & IBADAH (PANTAU)
            drawSectionHeader("3. PEMANTAUAN TUBUH & CATATAN IBADAH")
            val boxTop3 = y
            canvas.drawRoundRect(
                RectF(marginLeft, boxTop3, pageWidth - marginRight, boxTop3 + 52f),
                10f, 10f, cardAltFill
            )
            canvas.drawRoundRect(
                RectF(marginLeft, boxTop3, pageWidth - marginRight, boxTop3 + 52f),
                10f, 10f, borderPaint
            )
            canvas.drawText("Suhu Tubuh Basal : $suhu     |     Berat Badan Terakhir : $berat", marginLeft + 14f, boxTop3 + 20f, bodyPaint)
            canvas.drawText("Mazhab Fikih : $mazhab     |     Utang Puasa Ramadan : Sisa $sisaPuasa dari $totalPuasa hari", marginLeft + 14f, boxTop3 + 39f, bodyPaint)
            y = boxTop3 + 66f

            // BAGIAN 4: CATATAN GEJALA, MOOD & PERAWATAN (DENGAN DETEKSI FASE: SEBELUM / SAAT / SETELAH HAID)
            val idDateFmt = SimpleDateFormat("d MMMM yyyy", Locale("id", "ID"))

            // Fungsi otomatis menentukan apakah tanggal catatan terjadi Sebelum Haid, Saat Haid, atau Setelah Haid
            fun detectPhaseTag(tanggalStr: String): String {
                val parsedDate = try { idDateFmt.parse(tanggalStr.trim()) } catch (_: Exception) { null }
                    ?: return "Fase Siklus"
                val key = isoFmt.format(parsedDate)

                // 1. Cek jika tanggal tersebut sedang masa haid
                if (allMarked.contains(key)) {
                    var haidKe = 1
                    val temp = Calendar.getInstance().apply { time = parsedDate }
                    while (true) {
                        temp.add(Calendar.DAY_OF_MONTH, -1)
                        if (allMarked.contains(isoFmt.format(temp.time))) haidKe++ else break
                    }
                    return "Saat Haid (Hari ke-$haidKe)"
                }

                // 2. Cek apakah tanggal tersebut H-1 sampai H-7 sebelum awal haid berikutnya
                val nextPeriodStart = allMarked.firstOrNull { d ->
                    val prevCal = Calendar.getInstance().apply {
                        time = isoFmt.parse(d) ?: parsedDate
                        add(Calendar.DAY_OF_MONTH, -1)
                    }
                    d > key && !allMarked.contains(isoFmt.format(prevCal.time))
                }
                if (nextPeriodStart != null) {
                    val nextDate = isoFmt.parse(nextPeriodStart)
                    if (nextDate != null) {
                        val daysBefore = ((nextDate.time - parsedDate.time) / (1000 * 60 * 60 * 24)).toInt()
                        if (daysBefore in 1..7) {
                            return "Sebelum Haid / PMS (H-$daysBefore)"
                        }
                    }
                }

                // 3. Jika sudah melewati haid terakhir -> Masa Suci / Setelah Haid
                val lastPeriodBefore = allMarked.lastOrNull { it < key }
                if (lastPeriodBefore != null) {
                    val lastDate = isoFmt.parse(lastPeriodBefore)
                    if (lastDate != null) {
                        val daysAfter = ((parsedDate.time - lastDate.time) / (1000 * 60 * 60 * 24)).toInt()
                        return "Setelah Haid / Masa Suci (Hari ke-$daysAfter)"
                    }
                }

                return "Sebelum Haid / Masa Suci"
            }

            // Gabungkan catatan per tanggal yang sama agar tidak berulang-ulang
            val mergedLogsByDate = linkedMapOf<String, DiaryEntry>()
            logs.sortedByDescending {
                try { idDateFmt.parse(it.tanggal)?.time ?: 0L } catch (_: Exception) { 0L }
            }.forEach { entry ->
                val existing = mergedLogsByDate[entry.tanggal]
                if (existing == null) {
                    mergedLogsByDate[entry.tanggal] = entry
                } else {
                    val combinedGejala = (existing.gejala.split(",") + entry.gejala.split(","))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .joinToString(", ")
                    val combinedNote = listOf(existing.catatan, entry.catatan)
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .joinToString("; ")
                    mergedLogsByDate[entry.tanggal] = existing.copy(
                        gejala = combinedGejala,
                        catatan = combinedNote
                    )
                }
            }

            val cleanLogs = mergedLogsByDate.values.toList()
            drawSectionHeader("4. CATATAN GEJALA, MOOD & PERAWATAN (${cleanLogs.size} Hari Tercatat)")

            if (cleanLogs.isEmpty()) {
                canvas.drawText("Belum ada catatan gejala atau perawatan yang tersimpan.", marginLeft + 10f, y, mutedPaint)
                y += 22f
            } else {
                val logsByMonth = cleanLogs.groupBy { entry ->
                    val parts = entry.tanggal.split(" ")
                    if (parts.size >= 3) "${parts[1]} ${parts[2]}" else "Catatan Tersimpan"
                }

                logsByMonth.forEach { (bulanHeader, entriesInMonth) ->
                    // Pastikan judul bulan + minimal 1 kartu muat di halaman yang sama
                    checkNewPage(95f)
                    canvas.drawText("▸ Bulan $bulanHeader (${entriesInMonth.size} catatan)", marginLeft + 4f, y + 10f, monthGroupPaint)
                    y += 20f

                    entriesInMonth.forEach { log ->
                        val faseLabel = detectPhaseTag(log.tanggal)
                        val keluhanText = buildString {
                            append("Keluhan & Perawatan: ")
                            append(if (log.gejala.isNotBlank()) log.gejala else "-")
                            if (log.catatan.isNotBlank()) append(" (${log.catatan})")
                        }
                        val wrappedLines = wrapTextLines(keluhanText, bodyPaint, contentWidth - 28f)
                        val cardHeight = 44f + (wrappedLines.size * 14f)

                        checkNewPage(cardHeight + 10f)

                        val cTop = y
                        canvas.drawRoundRect(
                            RectF(marginLeft, cTop, pageWidth - marginRight, cTop + cardHeight),
                            8f, 8f, cardFill
                        )
                        canvas.drawRoundRect(
                            RectF(marginLeft, cTop, pageWidth - marginRight, cTop + cardHeight),
                            8f, 8f, borderPaint
                        )

                        // Baris 1: Tanggal + Badge Fase (Sebelum Haid / Saat Haid / Setelah Haid)
                        canvas.drawText(
                            "Tanggal ${log.tanggal}   •   [$faseLabel]",
                            marginLeft + 14f,
                            cTop + 16f,
                            boldDarkPaint
                        )

                        // Baris 2: Info Aliran & Mood
                        canvas.drawText(
                            "Aliran: ${log.aliran}   •   Mood: ${log.mood}",
                            marginLeft + 14f,
                            cTop + 31f,
                            monthGroupPaint
                        )

                        // Baris 3+: Keluhan & Perawatan lengkap (word-wrapped)
                        var lineY = cTop + 47f
                        wrappedLines.forEach { line ->
                            canvas.drawText(line, marginLeft + 14f, lineY, bodyPaint)
                            lineY += 14f
                        }

                        y = cTop + cardHeight + 8f
                    }
                    y += 6f
                }
            }

            drawFooter(canvas, pageNum)
            pdfDoc.finishPage(page)

            val fileName = "Laporan_Siklus_Lengkap_${System.currentTimeMillis()}.pdf"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = requireContext().contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                )
                if (uri != null) {
                    requireContext().contentResolver.openOutputStream(uri)?.use { out ->
                        pdfDoc.writeTo(out)
                    }
                }
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val file = File(dir, fileName)
                FileOutputStream(file).use { out -> pdfDoc.writeTo(out) }
            }
            pdfDoc.close()

            AlertDialog.Builder(requireContext())
                .setTitle("📄 Ekspor PDF Lengkap Berhasil!")
                .setMessage("Laporan berdesain rapi dengan pemisahan periode haid & catatan lengkap telah disimpan ke folder Download HP:\n\n$fileName")
                .setPositiveButton("OK", null)
                .show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Gagal membuat PDF: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    // ATUR KUNCI APLIKASI LENGKAP: PILIH POLA 3x3 INTERAKTIF, PIN ANGKA, ATAU KATA SANDI
    private fun showAturKunciBottomSheet(rootProfile: View, prefs: android.content.SharedPreferences) {
        val dialog = BottomSheetDialog(requireContext())
        val scroll = ScrollView(requireContext())
        val container = createBottomSheetContainer()

        val title = TextView(requireContext()).apply {
            text = "🔐 Atur Kunci Privasi Aplikasi"
            textSize = 19f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2B1B24"))
        }
        val sub = TextView(requireContext()).apply {
            text = "Pilih jenis kunci keamanan: Pola titik, PIN angka, atau Kata Sandi"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6D5A64"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6; bottomMargin = 20 }
        }
        container.addView(title)
        container.addView(sub)

        var selectedType = prefs.getString("app_lock_type", "pattern") ?: "pattern"
        var drawnPatternCode = ""

        val tabRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 3f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }

        val patternArea = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val tvPatternGuide = TextView(requireContext()).apply {
            text = "Hubungkan minimal 4 titik untuk membuat Pola:"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(requireContext(), R.color.primary_berry))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        val patternView = PatternGridView(requireContext()) { code ->
            drawnPatternCode = code
            tvPatternGuide.text = "✓ Pola terekam (${code.length} titik terhubung)"
        }.apply {
            layoutParams = LinearLayout.LayoutParams(540, 540)
        }
        patternArea.addView(tvPatternGuide)
        patternArea.addView(patternView)

        val etSecretInput = EditText(requireContext()).apply {
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#2B1B24"))
            setBackgroundResource(R.drawable.bg_pill_unselected)
            setPadding(32, 26, 32, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val tabs = mutableListOf<Pair<String, TextView>>()
        fun refreshLockModeUI() {
            tabs.forEach { (key, tv) ->
                val active = key == selectedType
                tv.setBackgroundResource(if (active) R.drawable.bg_pill_selected else R.drawable.bg_pill_unselected)
                tv.setTextColor(if (active) Color.WHITE else Color.parseColor("#2B1B24"))
                tv.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
            }
            when (selectedType) {
                "pattern" -> {
                    patternArea.visibility = View.VISIBLE
                    etSecretInput.visibility = View.GONE
                }
                "pin" -> {
                    patternArea.visibility = View.GONE
                    etSecretInput.visibility = View.VISIBLE
                    etSecretInput.setText("")
                    etSecretInput.hint = "Masukkan 4–6 angka PIN"
                    etSecretInput.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                }
                else -> {
                    patternArea.visibility = View.GONE
                    etSecretInput.visibility = View.VISIBLE
                    etSecretInput.setText("")
                    etSecretInput.hint = "Masukkan Kata Sandi (huruf/angka)"
                    etSecretInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
            }
        }

        listOf("pattern" to "⠿ Pola", "pin" to "🔢 PIN", "password" to "🔑 Sandi").forEach { (key, label) ->
            val tvTab = TextView(requireContext()).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(16, 20, 16, 20)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(6, 0, 6, 0)
                }
                setOnClickListener {
                    selectedType = key
                    refreshLockModeUI()
                }
            }
            tabs.add(key to tvTab)
            tabRow.addView(tvTab)
        }
        refreshLockModeUI()

        val btnSimpanKunci = Button(requireContext()).apply {
            text = "Simpan & Aktifkan Kunci"
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.primary_berry)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                124
            ).apply { topMargin = 24 }
            setOnClickListener {
                val secret = if (selectedType == "pattern") drawnPatternCode else etSecretInput.text.toString().trim()
                if (secret.length < 4) {
                    val msg = if (selectedType == "pattern") "Hubungkan minimal 4 titik pola!" else "Minimal 4 karakter/angka!"
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                prefs.edit()
                    .putBoolean("app_lock_enabled", true)
                    .putString("app_lock_type", selectedType)
                    .putString("app_lock_secret", secret)
                    .apply()
                updateLockStatusLabel(rootProfile, prefs)
                Toast.makeText(requireContext(), "Kunci aplikasi (${selectedType.uppercase()}) aktif ✓", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }

        val btnNonaktifkan = Button(requireContext()).apply {
            text = "Nonaktifkan Kunci"
            setTextColor(Color.parseColor("#C62828"))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FFEBEE"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                110
            ).apply { topMargin = 10 }
            setOnClickListener {
                prefs.edit()
                    .putBoolean("app_lock_enabled", false)
                    .remove("app_lock_secret")
                    .apply()
                updateLockStatusLabel(rootProfile, prefs)
                Toast.makeText(requireContext(), "Kunci aplikasi dinonaktifkan", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }

        container.addView(tabRow)
        container.addView(patternArea)
        container.addView(etSecretInput)
        container.addView(btnSimpanKunci)
        container.addView(btnNonaktifkan)
        scroll.addView(container)
        dialog.setContentView(scroll)
        dialog.show()
    }

    private fun updateLockStatusLabel(root: View, prefs: android.content.SharedPreferences) {
        val active = prefs.getBoolean("app_lock_enabled", false)
        val type = prefs.getString("app_lock_type", "pattern") ?: "pattern"
        val labelJenis = when (type) {
            "pattern" -> "Pola Titik"
            "pin" -> "PIN Angka"
            else -> "Kata Sandi"
        }
        root.findViewById<TextView>(R.id.tvStatusKunciAktif).text = if (active) {
            "Status: Terkunci dengan $labelJenis 🔒"
        } else {
            "Ekspor laporan lengkap ke PDF atau kunci aplikasi"
        }
    }

    private fun createBottomSheetContainer(): LinearLayout {
        return LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 28, 48, 48)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadii = floatArrayOf(56f, 56f, 56f, 56f, 0f, 0f, 0f, 0f)
            }
            val handle = View(requireContext()).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E0D6DA"))
                    cornerRadius = 12f
                }
                layoutParams = LinearLayout.LayoutParams(100, 10).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = 28
                }
            }
            addView(handle)
        }
    }

    // KOMPONEN GAMBAR POLA KUNCI 3x3 INTERAKTIF
    private class PatternGridView(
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
            strokeWidth = 12f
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
                canvas.drawCircle(cx, cy, if (isSel) 38f else 26f, ringPaint)
                canvas.drawCircle(cx, cy, if (isSel) 18f else 12f, dotPaint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            parent?.requestDisallowInterceptTouchEvent(true)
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
                    if (hypot(x - cx, y - cy) <= 65f) {
                        selectedNodes.add(i)
                    }
                }
            }
        }
    }
}