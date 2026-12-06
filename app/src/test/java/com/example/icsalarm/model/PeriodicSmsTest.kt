package com.example.icsalarm.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class PeriodicSmsTest {

    // 2026-12-07 bir pazartesi
    private val monday0700 = LocalDateTime.of(2026, 12, 7, 7, 0)

    @Test
    fun sameDayBeforeTimeFiresToday() {
        val next = PeriodicSms.nextOccurrence(DayOfWeek.MONDAY, 17, 0, monday0700)
        assertEquals(LocalDateTime.of(2026, 12, 7, 17, 0), next)
    }

    @Test
    fun sameDayAfterTimeFiresNextWeek() {
        val next = PeriodicSms.nextOccurrence(DayOfWeek.MONDAY, 17, 0, LocalDateTime.of(2026, 12, 7, 18, 0))
        assertEquals(LocalDateTime.of(2026, 12, 14, 17, 0), next)
    }

    @Test
    fun exactlyAtTimeFiresNextWeek() {
        val next = PeriodicSms.nextOccurrence(DayOfWeek.MONDAY, 17, 0, LocalDateTime.of(2026, 12, 7, 17, 0))
        assertEquals(LocalDateTime.of(2026, 12, 14, 17, 0), next)
    }

    @Test
    fun laterDayOfWeekFiresThisWeek() {
        val next = PeriodicSms.nextOccurrence(DayOfWeek.FRIDAY, 17, 0, monday0700)
        assertEquals(LocalDateTime.of(2026, 12, 11, 17, 0), next)
    }
}
