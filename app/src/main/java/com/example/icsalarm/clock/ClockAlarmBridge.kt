package com.example.icsalarm.clock

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.example.icsalarm.model.ImportedEvent
import com.example.icsalarm.model.Reminder
import com.example.icsalarm.model.ReminderPlan
import java.time.DayOfWeek
import java.time.temporal.ChronoUnit
import java.util.Calendar

/** Standart saat uygulamasına ACTION_SET_ALARM ile alarm gönderir. */
object ClockAlarmBridge {

    fun isAvailable(context: Context): Boolean =
        Intent(AlarmClock.ACTION_SET_ALARM).resolveActivity(context.packageManager) != null

    /** Bir etkinlik için reminder ayarına göre her alarm için bir Intent üretir. */
    fun buildIntents(event: ImportedEvent, reminder: Reminder): List<Intent> {
        val label = label(event)
        return ReminderPlan.alarmTimes(event.alarmTime, reminder).map { time ->
            // Alarm önceki güne düşerse tekrar günleri de aynı kadar kaydırılır
            val dayShift = ChronoUnit.DAYS.between(event.alarmTime.toLocalDate(), time.toLocalDate())
            Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, time.hour)
                putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                if (event.isRepeating) {
                    val days = event.repeatDays.map { it.plus(dayShift).toCalendarDay() }
                    putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(days))
                }
            }
        }
    }

    /** Etiket: başlık + kısa link. Uzun linkler (Teams) etikete sığmadığı için kısaltılır. */
    fun label(event: ImportedEvent): String {
        val title = event.title.take(60)
        val link = event.meetingLink ?: return title
        val shown = link.substringAfter("://")
        val linkPart = when {
            shown.length <= 40 -> shown
            link.contains("teams.microsoft.com") -> "Teams"
            else -> "Toplantı"
        }
        return "$title · $linkPart"
    }

    private fun DayOfWeek.toCalendarDay(): Int = when (this) {
        DayOfWeek.MONDAY -> Calendar.MONDAY
        DayOfWeek.TUESDAY -> Calendar.TUESDAY
        DayOfWeek.WEDNESDAY -> Calendar.WEDNESDAY
        DayOfWeek.THURSDAY -> Calendar.THURSDAY
        DayOfWeek.FRIDAY -> Calendar.FRIDAY
        DayOfWeek.SATURDAY -> Calendar.SATURDAY
        DayOfWeek.SUNDAY -> Calendar.SUNDAY
    }
}
