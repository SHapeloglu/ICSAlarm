package com.example.icsalarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.icsalarm.AppLog
import com.example.icsalarm.MainActivity
import com.example.icsalarm.model.ImportedEvent
import com.example.icsalarm.model.Reminder
import com.example.icsalarm.model.Schedule
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Alarmları AlarmManager.setAlarmClock ile kurar.
 * Bu yöntem Doze modunda da zamanında tetikler ve SCHEDULE_EXACT_ALARM izni gerektirmez.
 */
object AlarmScheduler {

    const val ACTION_RING = "com.example.icsalarm.action.RING"
    const val EXTRA_UID = "uid"
    const val EXTRA_INDEX = "index"
    /** Erteleme alarmlarının indeksi; hatırlatma listesinde yer almaz. */
    const val SNOOZE_INDEX = -1

    fun scheduleAll(context: Context, events: List<ImportedEvent>, now: LocalDateTime = LocalDateTime.now()) {
        events.forEach { scheduleEvent(context, it, now) }
    }

    /** Bir etkinliğin tüm hatırlatmalarını yeniden kurar. Kapalıysa yalnızca mevcut alarmları iptal eder. */
    fun scheduleEvent(context: Context, event: ImportedEvent, now: LocalDateTime = LocalDateTime.now()) {
        cancelEvent(context, event.uid)
        if (!event.enabled) return
        for (index in 0 until event.reminder.count) {
            scheduleIndex(context, event, index, now)
        }
    }

    fun scheduleIndex(context: Context, event: ImportedEvent, index: Int, now: LocalDateTime) {
        val at = Schedule.nextFireTime(event, index, now) ?: return
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val operation = firingIntent(context, event.uid, index)
        try {
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(millis, openAppIntent(context)), operation)
            AppLog.i(context, "kuruldu: ${event.title} #$index -> $at")
        } catch (e: SecurityException) {
            // Tam zamanlı izin yoksa en azından sistemin uygun bulduğu anda çalsın (gecikebilir)
            AppLog.e(context, "tam zamanlı alarm izni yok, yedek kuruluyor: ${event.title} #$index", e)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, operation)
        }
    }

    fun cancelEvent(context: Context, uid: String) {
        for (index in 0 until Reminder.COUNT_RANGE.last) {
            cancelOne(context, uid, index)
        }
        cancelOne(context, uid, SNOOZE_INDEX)
    }

    fun snooze(context: Context, uid: String, minutes: Long) {
        val millis = System.currentTimeMillis() + minutes * 60_000L
        context.getSystemService(AlarmManager::class.java).setAlarmClock(
            AlarmManager.AlarmClockInfo(millis, openAppIntent(context)),
            firingIntent(context, uid, SNOOZE_INDEX)
        )
    }

    private fun cancelOne(context: Context, uid: String, index: Int) {
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode(uid, index),
            receiverIntent(context, uid, index),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pending)
        pending.cancel()
    }

    private fun firingIntent(context: Context, uid: String, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(uid, index),
            receiverIntent(context, uid, index),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun receiverIntent(context: Context, uid: String, index: Int): Intent =
        Intent(context, AlarmReceiver::class.java)
            .setAction(ACTION_RING)
            .putExtra(EXTRA_UID, uid)
            .putExtra(EXTRA_INDEX, index)

    /** Sistem alarm simgesine dokunulunca açılacak ekran. */
    private fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun requestCode(uid: String, index: Int): Int = "$uid#$index".hashCode()
}
