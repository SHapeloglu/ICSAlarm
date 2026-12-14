package com.example.icsalarm.alarm

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.example.icsalarm.AppLog
import com.example.icsalarm.data.ImportStore
import com.example.icsalarm.model.ImportedEvent
import java.time.LocalDateTime

/** Alarm zamanı gelince çalışır: çalma servisini başlatır, SMS varsa gönderir ve tekrarlayan hatırlatmayı kurar. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmScheduler.ACTION_RING) return
        val uid = intent.getStringExtra(AlarmScheduler.EXTRA_UID) ?: return
        val index = intent.getIntExtra(AlarmScheduler.EXTRA_INDEX, AlarmScheduler.SNOOZE_INDEX)

        val event = ImportStore(context).get(uid) ?: return
        if (!event.enabled) return

        AppLog.i(context, "alarm çaldı: ${event.title} #$index")
        // "Sadece başkasına" seçildiyse bu telefonda çalma yapılmaz; SMS yine de gönderilir
        if (event.ringForMe) {
            AlarmWakeLock.acquire(context)
            RingFallback.ring(context, event)
        }

        if (index >= 0) {
            // Her planlı hatırlatmada bir SMS gider; ertele ile tekrar çalan alarmlarda gitmez
            event.smsNumber?.let { sendRingSms(context, event, it) }
            // Sistem alarmı biraz geç tetikleyebilir; bu yüzden bir dakika ileriden hesaplanır
            AlarmScheduler.scheduleIndex(context, event, index, LocalDateTime.now().plusMinutes(1))
        }
    }

    private fun sendRingSms(context: Context, event: ImportedEvent, number: String) {
        if (context.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            AppLog.e(context, "SMS gönderilemedi, izin yok: ${event.title}")
            return
        }
        Messenger.sendSms(context, number, Messenger.messageFor(listOf(event)), source = "Toplantı alarmı")
    }
}
