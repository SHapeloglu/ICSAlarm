package com.example.icsalarm.model

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * Seçilen günlerde, belirli saatte çalan kişisel hatırlatma ve/veya başkasına giden SMS.
 * Toplantılardan bağımsızdır.
 */
data class PeriodicSms(
    val id: String,
    /** Alarm başlığı ve SMS metni. */
    val message: String,
    /** SMS alıcısı. Null ise SMS gönderilmez. */
    val number: String?,
    /** Bu telefonda alarm çalsın mı. */
    val ringForMe: Boolean,
    val hour: Int,
    val minute: Int,
    val days: Set<DayOfWeek>,
    val enabled: Boolean = true
) {
    companion object {
        /** Verilen gün için [now] anından sonraki ilk tetiklenme zamanı. */
        fun nextOccurrence(day: DayOfWeek, hour: Int, minute: Int, now: LocalDateTime): LocalDateTime {
            var candidate = now.toLocalDate()
                .with(TemporalAdjusters.nextOrSame(day))
                .atTime(LocalTime.of(hour, minute))
            if (!candidate.isAfter(now)) candidate = candidate.plusWeeks(1)
            return candidate
        }
    }
}
