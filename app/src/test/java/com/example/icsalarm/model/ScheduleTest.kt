package com.example.icsalarm.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class ScheduleTest {

    private fun event(
        alarm: LocalDateTime,
        repeatDays: Set<DayOfWeek> = emptySet(),
        reminder: Reminder = Reminder()
    ) = ImportedEvent(
        uid = "u",
        title = "t",
        alarmTime = alarm,
        repeatDays = repeatDays,
        meetingLink = null,
        ruleNote = null,
        reminder = reminder
    )

    @Test
    fun pastOneOffHasNoFireTime() {
        val e = event(LocalDateTime.of(2000, 1, 1, 10, 0))
        assertNull(Schedule.nextFireTime(e, 0, LocalDateTime.of(2026, 12, 5, 0, 0)))
    }

    @Test
    fun weeklyPicksNextSelectedDay() {
        // 2099-01-05 bir Pazartesi; Pazartesi 10:00'dan sonra bir sonraki gün Çarşamba 2099-01-07
        val e = event(LocalDateTime.of(2099, 1, 5, 9, 45), setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        assertEquals(
            LocalDateTime.of(2099, 1, 7, 9, 45),
            Schedule.nextFireTime(e, 0, LocalDateTime.of(2099, 1, 5, 10, 0))
        )
    }

    @Test
    fun secondReminderIsFiveMinutesEarlier() {
        val e = event(
            LocalDateTime.of(2099, 1, 5, 16, 0),
            reminder = Reminder(count = 2, intervalMinutes = 5)
        )
        assertEquals(
            LocalDateTime.of(2099, 1, 5, 15, 55),
            Schedule.nextFireTime(e, 1, LocalDateTime.of(2099, 1, 5, 9, 0))
        )
    }
}
