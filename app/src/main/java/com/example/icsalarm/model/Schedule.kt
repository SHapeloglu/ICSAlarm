package com.example.icsalarm.model

import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Alarm zamanı hesapları. Android'e bağımlı değildir, JVM üzerinde test edilebilir. */
object Schedule {

    /** Tüm hatırlatma zamanları: ilk alarm ve aralıklı önceki alarmlar. */
    fun reminderTimes(event: ImportedEvent): List<LocalDateTime> =
        ReminderPlan.alarmTimes(event.alarmTime, event.reminder)

    /**
     * index'inci hatırlatmanın [now] anından sonraki tetiklenme zamanı.
     * Tek seferlik ve zamanı geçmişse null döner.
     */
    fun nextFireTime(event: ImportedEvent, index: Int, now: LocalDateTime): LocalDateTime? {
        val base = reminderTimes(event).getOrNull(index) ?: return null
        if (!event.isRepeating) return base.takeIf { it.isAfter(now) }

        // Hatırlatma farklı bir güne düşüyorsa (gece yarısını geçen aralık) tekrar günleri aynı kadar kaydırılır
        val shift = ChronoUnit.DAYS.between(event.alarmTime.toLocalDate(), base.toLocalDate())
        val allowedDays = event.repeatDays.map { it.plus(shift) }.toSet()
        val time = base.toLocalTime()

        for (offset in 0L..7L) {
            val candidate = now.toLocalDate().plusDays(offset).atTime(time)
            if (candidate.isAfter(now) && candidate.dayOfWeek in allowedDays) return candidate
        }
        return null
    }
}
