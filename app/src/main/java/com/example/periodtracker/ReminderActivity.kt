package com.example.periodtracker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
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
import java.util.Calendar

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
                customTitle = "Pengingat Siklus & Pembalut 🌸",
                customBody = "Jangan lupa minum air putih & bawa pembalut hari ini ya!"
            )
        }
    }

    companion object {
        fun sendSmartReminderNotification(
            context: Context,
            prefs: android.content.SharedPreferences,
            isPrivateMode: Boolean = false,
            customTitle: String = "Pengingat Period Tracker",
            customBody: String = "Waktunya cek catatan siklusmu hari ini!"
        ) {
            val jamTenangAktif = prefs.getBoolean("sw_jam_tenang", true)
            val jamSekarang = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val sedangJamTenang = jamTenangAktif && (jamSekarang >= 22 || jamSekarang < 6)

            // Ambil pilihan dari Profil; jika sedang Jam Tenang otomatis ubah ke senyap
            val savedMode = prefs.getString("notif_sound_mode", "popup") ?: "popup"
            val effectiveMode = if (sedangJamTenang) "silent" else savedMode

            val channelId = "period_notif_$effectiveMode"
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val importance = when (effectiveMode) {
                    "alarm", "popup" -> NotificationManager.IMPORTANCE_HIGH
                    else -> NotificationManager.IMPORTANCE_LOW
                }
                val channel = NotificationChannel(channelId, "Pengingat Siklus ($effectiveMode)", importance).apply {
                    enableVibration(effectiveMode != "silent")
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

            // Bunyikan alarm & getar langsung jika mode Alarm dipilih
            if (effectiveMode == "alarm") {
                try {
                    val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    val ringtone = RingtoneManager.getRingtone(context, alarmUri)
                    ringtone?.play()
                    Handler(Looper.getMainLooper()).postDelayed({
                        try { ringtone?.stop() } catch (_: Exception) {}
                    }, 3000)

                    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator?.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
                    }
                } catch (_: Exception) {
                }
            }

            val title = if (isPrivateMode) "Catatan Pribadi" else customTitle
            val body = if (isPrivateMode) "Ada 1 pengingat baru untukmu." else customBody

            val notif = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(if (effectiveMode == "silent") NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()

            manager.notify(202, notif)
        }
    }
}