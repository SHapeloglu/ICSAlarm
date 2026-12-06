package com.example.icsalarm.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.icsalarm.AppLog
import com.example.icsalarm.R
import com.example.icsalarm.data.ImportStore
import com.example.icsalarm.model.EventDetails
import com.example.icsalarm.model.ImportedEvent

/** Alarm çalarken ses, titreşim ve bildirim verir. Ön plan servisi olarak çalışır. */
class RingService : Service() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRinging()
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                intent.getStringExtra(EXTRA_UID)?.let { AlarmScheduler.snooze(this, it, SNOOZE_MINUTES) }
                stopRinging()
                return START_NOT_STICKY
            }
        }

        val uid = intent?.getStringExtra(EXTRA_UID)
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Alarm"
        val link = intent?.getStringExtra(EXTRA_LINK)
        val sound = intent?.getStringExtra(EXTRA_SOUND)
        val vibrate = intent?.getBooleanExtra(EXTRA_VIBRATE, true) ?: true

        // Toplantı bilgileri (saat, yer, düzenleyen, katılımcılar) kayıttan okunur
        val body = uid?.let { ImportStore(this).get(it) }?.let { EventDetails.infoLines(it).joinToString("\n") }

        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(title, link, uid, body),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        )
        startRinging(sound, vibrate)
        // Servis artık kendi kendini uyanık tutuyor; alıcının kilidi bırakılır
        AlarmWakeLock.release()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseRinging()
        super.onDestroy()
    }

    private fun startRinging(soundUri: String?, vibrate: Boolean) {
        releaseRinging()
        // Sıra: seçilen ses → telefonun alarm sesi → bildirim sesi. Sessiz kalmamak için son çare de denenir.
        val candidates = listOfNotNull(
            soundUri?.let { Uri.parse(it) },
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ).distinct()
        if (candidates.none { playSound(it) }) {
            // Hiçbir ses çalınamazsa bildirim ve titreşim yine de çalışır
            AppLog.e(this, "hiçbir zil sesi çalınamadı")
        }

        if (vibrate) {
            vibrator = getSystemService(Vibrator::class.java)
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 800), 0))
        }
    }

    private fun playSound(uri: Uri): Boolean {
        val mediaPlayer = MediaPlayer()
        return try {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mediaPlayer.setDataSource(this, uri)
            mediaPlayer.isLooping = true
            mediaPlayer.prepare()
            mediaPlayer.start()
            player = mediaPlayer
            true
        } catch (e: Exception) {
            mediaPlayer.release()
            AppLog.e(this, "zil sesi çalınamadı: $uri", e)
            false
        }
    }

    private fun releaseRinging() {
        player?.runCatching {
            stop()
            release()
        }
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun stopRinging() {
        releaseRinging()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Alarmlar", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alarm çaldığında gösterilir"
            setSound(null, null) // ses MediaPlayer ile çalınıyor
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, link: String?, uid: String?, body: String?): Notification {
        val fullScreen = PendingIntent.getActivity(
            this,
            1,
            Intent(this, RingActivity::class.java)
                .putExtra(EXTRA_UID, uid)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_LINK, link)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val snooze = PendingIntent.getService(
            this, 2, serviceIntent(ACTION_SNOOZE, uid),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 3, serviceIntent(ACTION_STOP, uid),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_notification)
            .setContentTitle(title)
            .setContentText(body?.lineSequence()?.firstOrNull() ?: link ?: "Alarm çalıyor")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(listOfNotNull(body, link).joinToString("\n").ifEmpty { "Alarm çalıyor" })
            )
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(fullScreen, true)
            .addAction(0, "Ertele", snooze)
            .addAction(0, "Kapat", stop)
            .build()
    }

    private fun serviceIntent(action: String, uid: String?): Intent =
        Intent(this, RingService::class.java).setAction(action).putExtra(EXTRA_UID, uid)

    companion object {
        const val ACTION_STOP = "com.example.icsalarm.action.STOP"
        const val ACTION_SNOOZE = "com.example.icsalarm.action.SNOOZE"
        const val EXTRA_UID = "uid"
        const val EXTRA_TITLE = "title"
        const val EXTRA_LINK = "link"
        const val EXTRA_SOUND = "sound"
        const val EXTRA_VIBRATE = "vibrate"

        private const val CHANNEL_ID = "alarm_ring"
        private const val NOTIFICATION_ID = 1001
        private const val SNOOZE_MINUTES = 10L

        fun start(context: Context, event: ImportedEvent) {
            val intent = Intent(context, RingService::class.java)
                .putExtra(EXTRA_UID, event.uid)
                .putExtra(EXTRA_TITLE, event.title)
                .putExtra(EXTRA_LINK, event.meetingLink)
                .putExtra(EXTRA_SOUND, event.soundUri)
                .putExtra(EXTRA_VIBRATE, event.vibrate)
            context.startForegroundService(intent)
        }
    }
}
