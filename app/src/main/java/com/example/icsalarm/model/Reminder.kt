package com.example.icsalarm.model

import java.time.LocalDateTime

/**
 * Bir etkinlik için kaç alarm kurulacağı ve aralarındaki dakika.
 * İlk alarm etkinlik saatindedir; sonrakiler her biri [intervalMinutes] dakika öncesine kurulur.
 * Örnek: 16:00'da toplantı, count = 2, intervalMinutes = 5 → 16:00 ve 15:55.
 */
data class Reminder(val count: Int = 1, val intervalMinutes: Int = 5) {
    companion object {
        val COUNT_RANGE = 1..10
        val INTERVAL_RANGE = 1..60
    }
}

object ReminderPlan {
    fun alarmTimes(first: LocalDateTime, reminder: Reminder): List<LocalDateTime> =
        (0 until reminder.count).map { first.minusMinutes(it.toLong() * reminder.intervalMinutes) }
}
