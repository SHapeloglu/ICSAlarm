package com.example.icsalarm.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class CalendarSourceTest {

    private val utc = ZoneId.of("UTC")
    private val now = LocalDateTime.of(2030, 1, 1, 9, 0)

    private fun millis(ldt: LocalDateTime) = ldt.atZone(utc).toInstant().toEpochMilli()

    private fun row(
        begin: LocalDateTime = LocalDateTime.of(2030, 1, 1, 10, 0),
        allDay: Boolean = false,
        title: String? = "Haftalık toplantı",
        description: String? = null,
        location: String? = null
    ) = CalendarRow(
        eventId = 42L,
        beginMillis = millis(begin),
        endMillis = millis(begin.plusHours(1)),
        title = title,
        description = description,
        location = location,
        allDay = allDay
    )

    @Test
    fun timedEventBecomesAlarmAtStart() {
        val e = CalendarSource.toImported(row(), now, utc)!!
        assertEquals(LocalDateTime.of(2030, 1, 1, 10, 0), e.alarmTime)
        assertEquals(LocalDateTime.of(2030, 1, 1, 11, 0), e.endTime)
        assertEquals("Haftalık toplantı", e.title)
        assertEquals("cal-42-${millis(LocalDateTime.of(2030, 1, 1, 10, 0))}", e.uid)
        assertTrue(e.repeatDays.isEmpty())
    }

    @Test
    fun allDayEventIsSkipped() {
        assertNull(CalendarSource.toImported(row(allDay = true), now, utc))
    }

    @Test
    fun pastEventIsSkipped() {
        assertNull(CalendarSource.toImported(row(begin = LocalDateTime.of(2029, 12, 31, 10, 0)), now, utc))
    }

    @Test
    fun meetingLinkComesFromDescriptionAndIsNotRepeatedAsLocation() {
        val link = "https://meet.google.com/abc-defg-hij"
        val e = CalendarSource.toImported(
            row(description = "Katılım: $link\nGündem", location = link),
            now,
            utc
        )!!
        assertEquals(link, e.meetingLink)
        assertNull(e.location)
        assertEquals("Katılım: $link\nGündem", e.description)
    }

    @Test
    fun blankTitleFallsBackToDefault() {
        val e = CalendarSource.toImported(row(title = "   "), now, utc)!!
        assertEquals("Etkinlik", e.title)
    }
}
