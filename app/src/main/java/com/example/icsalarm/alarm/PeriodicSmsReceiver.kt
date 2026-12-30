package com.example.icsalarm.alarm

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.example.icsalarm.AppLog
import com.example.icsalarm.data.PeriodicSmsStore
import com.example.icsalarm.model.ImportedEvent
import java.time.DayOfWeek
import java.time.LocalDateTime

/** Periyodik zaman gelince: kişisel alarmı çalar, varsa SMS gönderir ve bir sonraki haftayı kurar. */
class PeriodicSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PeriodicSmsScheduler.ACTION) return
        val id = intent.getStringExtra(PeriodicSmsScheduler.EXTRA_ID) ?: return
        val day = intent.getStringExtra(PeriodicSmsScheduler.EXTRA_DAY)
            ?.let { runCatching { DayOfWeek.valueOf(it) }.getOrNull() } ?: return

        val item = PeriodicSmsStore(context).get(id) ?: return
        // Kayıt kapatıldıysa, silindiyse ya da gün seçimi değiştiyse bu tetiklenme atlanır
        if (!item.enabled || day !in item.days) return

        if (item.ringForMe) {
            // Alarm ekranı ve bildirim, metni başlık olarak gösterir
            AlarmWakeLock.acquire(context)
            RingFallback.ring(
                context,
                ImportedEvent(
                    uid = item.id,
                    title = item.message,
                    alarmTime = LocalDateTime.now(),
                    repeatDays = emptySet(),
                    meetingLink = null,
                    ruleNote = null
                )
            )
        }

        item.number?.let { number ->
            if (context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                Messenger.sendSms(context, number, item.message, source = "Periyodik hatırlatma")
            } else {
                AppLog.e(context, "periyodik SMS gönderilemedi, izin yok")
            }
        }

        // Bir dakika ileriden hesaplanır ki aynı tetiklenme tekrar bugüne düşmesin
        PeriodicSmsScheduler.scheduleDay(context, item, day, LocalDateTime.now().plusMinutes(1))
    }
}
