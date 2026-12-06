package com.example.icsalarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.icsalarm.MainActivity
import com.example.icsalarm.model.PeriodicSms
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

/** Periyodik SMS'lerin her gün için bir sonraki tetiklenmesini kurar. */
object PeriodicSmsScheduler {

    const val ACTION = "com.example.icsalarm.action.PERIODIC_SMS"
    const val EXTRA_ID = "id"
    const val EXTRA_DAY = "day"

    fun scheduleAll(context: Context, items: List<PeriodicSms>, now: LocalDateTime = LocalDateTime.now()) {
        items.forEach { schedule(context, it, now) }
    }

    /** Önce mevcut zamanlamayı iptal eder, sonra etkinse seçili günler için kurar. */
    fun schedule(context: Context, item: PeriodicSms, now: LocalDateTime = LocalDateTime.now()) {
        cancel(context, item.id)
        if (!item.enabled) return
        item.days.forEach { day -> scheduleDay(context, item, day, now) }
    }

    fun cancel(context: Context, id: String) {
        DayOfWeek.values().forEach { day -> cancelOne(context, id, day) }
    }

    /** Verilen gün için bir sonraki tetiklenmeyi kurar. Receiver da bunu kullanarak haftalık döngüyü sürdürür. */
    fun scheduleDay(context: Context, item: PeriodicSms, day: DayOfWeek, now: LocalDateTime) {
        val at = PeriodicSms.nextOccurrence(day, item.hour, item.minute, now)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.setAlarmClock(
            AlarmManager.AlarmClockInfo(millis, openAppIntent(context)),
            firingIntent(context, item.id, day)
        )
    }

    private fun cancelOne(context: Context, id: String, day: DayOfWeek) {
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode(id, day),
            receiverIntent(context, id, day),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pending)
        pending.cancel()
    }

    private fun firingIntent(context: Context, id: String, day: DayOfWeek): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(id, day),
            receiverIntent(context, id, day),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun receiverIntent(context: Context, id: String, day: DayOfWeek): Intent =
        Intent(context, PeriodicSmsReceiver::class.java)
            .setAction(ACTION)
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_DAY, day.name)

    /** Alarm simgesine dokunulunca açılacak ekran. */
    private fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun requestCode(id: String, day: DayOfWeek): Int = "periodic#$id#${day.name}".hashCode()
}
