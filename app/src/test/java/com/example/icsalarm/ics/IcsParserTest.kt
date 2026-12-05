package com.example.icsalarm.ics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

class IcsParserTest {

    private val utc = ZoneId.of("UTC")
    private val now = LocalDateTime.of(2000, 1, 1, 0, 0)

    @Test
    fun googleMeetWeeklyWithAlarmAndLink() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:abc-1@google.com
            DTSTART:20990105T100000Z
            DTEND:20990105T110000Z
            SUMMARY:Haftalık toplantı
            DESCRIPTION:Katılım: https://meet.google.com/abc-defg-hij\nBaşka bir şey
            RRULE:FREQ=WEEKLY;BYDAY=MO,WE
            BEGIN:VALARM
            TRIGGER:-PT15M
            ACTION:DISPLAY
            END:VALARM
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val e = IcsParser.parse(ics, now, utc).single()
        assertEquals("Haftalık toplantı", e.title)
        assertEquals(LocalDateTime.of(2099, 1, 5, 9, 45), e.alarmTime)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), e.repeatDays)
        assertEquals("https://meet.google.com/abc-defg-hij", e.meetingLink)
    }

    @Test
    fun teamsWithWindowsTimezoneAndNoAlarm() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:teams-1
            DTSTART;TZID=Turkey Standard Time:20990106T130000
            SUMMARY:Proje görüşmesi
            DESCRIPTION:Teams toplantısı\nhttps://teams.microsoft.com/l/meetup-join/19%3ameeting_xyz
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val e = IcsParser.parse(ics, now, utc).single()
        // 13:00 Istanbul (UTC+3) = 10:00 UTC; alarm yok, başlangıçta kurulur
        assertEquals(LocalDateTime.of(2099, 1, 6, 10, 0), e.alarmTime)
        assertTrue(e.repeatDays.isEmpty())
        assertTrue(e.meetingLink!!.startsWith("https://teams.microsoft.com/"))
    }

    @Test
    fun pastOneOffAndAllDayEventsAreSkipped() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:old
            DTSTART:19990101T100000Z
            SUMMARY:Eski
            END:VEVENT
            BEGIN:VEVENT
            UID:allday
            DTSTART;VALUE=DATE:20990101
            SUMMARY:Tüm gün
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        assertTrue(IcsParser.parse(ics, now, utc).isEmpty())
    }
}
