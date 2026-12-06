package com.example.icsalarm.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.example.icsalarm.AppLog
import com.example.icsalarm.R
import com.example.icsalarm.model.ImportedEvent

/**
 * Alarmı çalma servisi olarak başlatır. Servis başlatılamazsa (Android, tam zamanlı olmayan alarmlarda
 * arka planda ön plan servisi başlatmayı engelliyor) alarm sessiz kalmasın diye tam ekran bildirimle çalar.
 * Bildirim sesi alarm kanalından gelir; her alarmın kendi sesi bu yolda kullanılamaz.
 */
object RingFallback {

    private const val CHANNEL_ID = "alarm_fallback"
    private const val NOTIFICATION_ID = 1002

    fun ring(context: Context, event: ImportedEvent) {
        try {
            RingService.start(context, event)
        } catch (e: IllegalStateException) {
            AppLog.e(context, "çalma servisi başlatılamadı, tam ekran bildirimle çalınıyor: ${event.title}", e)
            notify(context, event)
            AlarmWakeLock.release()
        }
    }

    private fun notify(context: Context, event: ImportedEvent) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Alarm yedek", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Çalma servisi başlatılamadığında gösterilen alarm"
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    enableVibration(true)
                }
            )
        }
        val fullScreen = PendingIntent.getActivity(
            context,
            4,
            Intent(context, RingActivity::class.java)
                .putExtra(RingService.EXTRA_UID, event.uid)
                .putExtra(RingService.EXTRA_TITLE, event.title)
                .putExtra(RingService.EXTRA_LINK, event.meetingLink)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_notification)
            .setContentTitle(event.title)
            .setContentText(event.meetingLink ?: "Alarm çalıyor")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(true)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
}
