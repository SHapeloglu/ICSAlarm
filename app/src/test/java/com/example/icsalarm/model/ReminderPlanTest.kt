package com.example.icsalarm.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class ReminderPlanTest {

    @Test
    fun secondAlarmIsIntervalMinutesBeforeEventTime() {
        val times = ReminderPlan.alarmTimes(
            LocalDateTime.of(2099, 1, 5, 16, 0),
            Reminder(count = 2, intervalMinutes = 5)
        )
        assertEquals(
            listOf(LocalDateTime.of(2099, 1, 5, 16, 0), LocalDateTime.of(2099, 1, 5, 15, 55)),
            times
        )
    }

    @Test
    fun singleReminderIsOnlyEventTime() {
        val times = ReminderPlan.alarmTimes(LocalDateTime.of(2099, 1, 5, 16, 0), Reminder(count = 1))
        assertEquals(listOf(LocalDateTime.of(2099, 1, 5, 16, 0)), times)
    }
}
