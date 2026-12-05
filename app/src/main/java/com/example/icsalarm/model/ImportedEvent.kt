package com.example.icsalarm.model

import java.time.DayOfWeek
import java.time.LocalDateTime

/** .ics dosyasından üretilen, saat uygulamasına gönderilebilecek bir etkinlik. */
data class ImportedEvent(
    val uid: String,
    val title: String,
    /** Cihazın yerel saatine çevrilmiş, ilk alarm zamanı. */
    val alarmTime: LocalDateTime,
    /** Boşsa tek seferlik alarm. */
    val repeatDays: Set<DayOfWeek>,
    val meetingLink: String?,
    /** Desteklenmeyen RRULE bileşenleri için kullanıcıya gösterilecek not. */
    val ruleNote: String?,
    val sentToClock: Boolean = false
) {
    val isRepeating: Boolean get() = repeatDays.isNotEmpty()
}
