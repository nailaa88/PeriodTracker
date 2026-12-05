package com.example.periodtracker

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ReminderActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reminder)

        val prefs = getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        findViewById<TextView>(R.id.btnBackReminder).setOnClickListener { finish() }

        val swPrivasi = findViewById<MaterialSwitch>(R.id.swPrivasi)
        findViewById<Button>(R.id.btnTesNotif).setOnClickListener {
            sendSmartReminderNotification(
                context = this,
                prefs = prefs,
                isPrivateMode = swPrivasi.isChecked,
                customTitle = "Pengingat Pagi • Period Tracker 🌸",
                customBody = "Aktivitas hari ini: jangan lupa bawa pembalut ya!"
            )
        }
    }

    companion object {
        fun sendSmartReminderNotification(
            context: Context,
            prefs: android.content.SharedPreferences,
            isPrivateMode: Boolean = false,
            customTitle: String = "Pengingat Period Tracker",
            customBody: String = "Aktivitas hari ini: jangan lupa bawa pembalut ya!",
            notifId: Int = 202
        ) {
            val jamTenangAktif = prefs.getBoolean("sw_jam_tenang", true)
            val jamSekarang = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val sedangJamTenang = jamTenangAktif && (jamSekarang >= 22 || jamSekarang < 6)

            val savedMode = prefs.getString("notif_sound_mode", "popup") ?: "popup"
            val effectiveMode = if (sedangJamTenang) "silent" else savedMode
            val channelId = "period_notif_v4_$effectiveMode"

            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val importance = when (effectiveMode) {
                    "alarm", "popup" -> NotificationManager.IMPORTANCE_HIGH
                    else -> NotificationManager.IMPORTANCE_LOW
                }
                val channel = NotificationChannel(channelId, "Pengingat Siklus ($effectiveMode)", importance).apply {
                    description = "Notifikasi pengingat haid dan aktivitas harian"
                    enableLights(true)
                    lightColor = Color.MAGENTA
                    enableVibration(effectiveMode != "silent")
                    vibrationPattern = longArrayOf(0, 400, 200, 400)
                    when (effectiveMode) {
                        "alarm" -> {
                            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                            val audioAttr = AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                            setSound(alarmUri, audioAttr)
                        }
                        "popup" -> {
                            val notifUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                            setSound(notifUri, null)
                        }
                        else -> setSound(null, null)
                    }
                }
                manager.createNotificationChannel(channel)
            }

            if (effectiveMode == "alarm") {
                try {
                    val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    val ringtone = RingtoneManager.getRingtone(context, alarmUri)
                    ringtone?.play()
                    Handler(Looper.getMainLooper()).postDelayed({
                        try { ringtone?.stop() } catch (_: Exception) {}
                    }, 3500)

                    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator?.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
                    }
                } catch (_: Exception) {
                }
            }

            val openAppIntent = PendingIntent.getActivity(
                context,
                notifId,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = if (isPrivateMode) "Catatan Pribadi" else customTitle
            val body = if (isPrivateMode) "Ada 1 pengingat baru untukmu." else customBody

            val notif = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setDefaults(if (effectiveMode == "silent") 0 else NotificationCompat.DEFAULT_ALL)
                .setPriority(if (effectiveMode == "silent") NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_MAX)
                .setContentIntent(openAppIntent)
                .setAutoCancel(true)
                .build()

            manager.notify(notifId, notif)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("PeriodTrackerPrefs", Context.MODE_PRIVATE)
        val reminderType = intent.getStringExtra("reminder_type") ?: return
        val reqCode = intent.getIntExtra("req_code", 100)
        val hour = intent.getIntExtra("hour", 7)
        val minute = intent.getIntExtra("minute", 0)

        // Jadwalkan ulang alarm untuk besok pada jam yang sama
        rescheduleTomorrow(context, reqCode, reminderType, hour, minute)

        val phase = checkCyclePhase(prefs)
        val isPregnancyMode = prefs.getBoolean("pregnancy_mode_enabled", false)

        // Pengecekan khusus pada alarm pagi (jam 07.00):
        // Jika telat haid >= 30 hari dari jadwal prediksi & belum mengaktifkan Mode Kehamilan,
        // tampilkan notifikasi saran periksa ke dokter / tes kehamilan.
        if (reminderType == "pembalut" && phase.isTelatSatuBulan && !isPregnancyMode) {
            ReminderActivity.sendSmartReminderNotification(
                context = context,
                prefs = prefs,
                isPrivateMode = false,
                customTitle = "Saran Kesehatan Siklus 🩺",
                customBody = "Haidmu sudah terlambat lebih dari 30 hari dari perkiraan. Pertimbangkan untuk melakukan tes kehamilan atau berkonsultasi ke dokter ya!",
                notifId = 305
            )
            return
        }

        val isSwitchEnabled = when (reminderType) {
            "pembalut" -> prefs.getBoolean("sw_bawa_pembalut", true)
            "persiapan" -> prefs.getBoolean("sw_persiapan_haid", true)
            "air_minum" -> prefs.getBoolean("sw_air_minum", true)
            "istirahat" -> prefs.getBoolean("sw_istirahat", true)
            "masa_subur" -> prefs.getBoolean("sw_masa_subur", true)
            else -> false
        }
        if (!isSwitchEnabled) return

        // 1. Air minum HANYA muncul saat masa haid (masa suci tidak muncul)
        if (reminderType == "air_minum" && !phase.isSedangHaid) {
            return
        }
        // 2. Bawa pembalut jam 07.00 muncul saat menjelang haid atau sedang masa haid
        if (reminderType == "pembalut" && !(phase.isSedangHaid || phase.isMenjelangHaid)) {
            return
        }
        // 3. Persiapan haid hanya muncul saat H-3 sampai H-1 sebelum prediksi
        if (reminderType == "persiapan" && !phase.isMenjelangHaid) {
            return
        }

        val (title, body) = when (reminderType) {
            "pembalut" -> Pair(
                "Pengingat Pagi • Period Tracker",
                "Aktivitas hari ini: jangan lupa bawa pembalut ya!"
            )
            "air_minum" -> Pair(
                "Pengingat Minum Masa Haid 💧",
                "Kamu sedang masa haid, jangan lupa minum air putih agar tubuh tetap segar & kram berkurang!"
            )
            "persiapan" -> Pair(
                "Persiapan Haid H-3 🌸",
                "Perkiraan haid tinggal beberapa hari lagi. Yuk siapkan pembalut & kebutuhan harianmu!"
            )
            "istirahat" -> Pair(
                "Waktunya Istirahat 🌙",
                "Sudah pukul 21.30, yuk istirahat cukup agar ritme hormonmu tetap seimbang."
            )
            "masa_subur" -> Pair(
                "Info Masa Subur ✨",
                "Cek kalender siklusmu untuk memantau perkiraan masa subur hari ini."
            )
            else -> Pair("Period Tracker", "Cek catatan siklusmu hari ini.")
        }

        ReminderActivity.sendSmartReminderNotification(
            context = context,
            prefs = prefs,
            isPrivateMode = false,
            customTitle = title,
            customBody = body,
            notifId = reqCode
        )
    }

    private data class CyclePhaseStatus(
        val isSedangHaid: Boolean,
        val isMenjelangHaid: Boolean,
        val isTelatSatuBulan: Boolean
    )

    private fun checkCyclePhase(prefs: android.content.SharedPreferences): CyclePhaseStatus {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayKey = isoFmt.format(today.time)
        val markedSet = (prefs.getStringSet("markedPeriodDates", emptySet()) ?: emptySet()).sorted()

        if (markedSet.isEmpty()) {
            return CyclePhaseStatus(
                isSedangHaid = true,
                isMenjelangHaid = true,
                isTelatSatuBulan = false
            )
        }

        val sedangHaid = markedSet.contains(todayKey)
        val panjangSiklus = prefs.getInt("panjangSiklus", 28)
        val lastDateStr = markedSet.lastOrNull { it <= todayKey }
        var menjelangHaid = false
        var telatSatuBulan = false

        if (lastDateStr != null) {
            val startCal = Calendar.getInstance().apply {
                time = isoFmt.parse(lastDateStr) ?: today.time
            }
            while (true) {
                val prevCal = (startCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
                if (markedSet.contains(isoFmt.format(prevCal.time))) {
                    startCal.time = prevCal.time
                } else {
                    break
                }
            }
            val nextPredictedCal = (startCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, panjangSiklus)
            }
            val diffDays = ((nextPredictedCal.timeInMillis - today.timeInMillis) / (1000 * 60 * 60 * 24)).toInt()

            if (diffDays in 0..3) {
                menjelangHaid = true
            }
            // Jika sudah melewati tanggal perkiraan haid selama 30 hari atau lebih
            if (!sedangHaid && diffDays <= -30) {
                telatSatuBulan = true
            }
        }

        return CyclePhaseStatus(
            isSedangHaid = sedangHaid,
            isMenjelangHaid = menjelangHaid,
            isTelatSatuBulan = telatSatuBulan
        )
    }

    private fun rescheduleTomorrow(
        context: Context,
        reqCode: Int,
        reminderType: String,
        hour: Int,
        minute: Int
    ) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                putExtra("reminder_type", reminderType)
                putExtra("req_code", reqCode)
                putExtra("hour", hour)
                putExtra("minute", minute)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            }
        } catch (_: Exception) {
        }
    }
}