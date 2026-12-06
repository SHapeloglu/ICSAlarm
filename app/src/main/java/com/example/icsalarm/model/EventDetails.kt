package com.example.icsalarm.model

import java.time.format.DateTimeFormatter
import java.util.Locale

/** Alarm ekranı, bildirim ve kartta gösterilen toplantı bilgilerini hazırlar. */
object EventDetails {

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", Locale.forLanguageTag("tr"))
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** Örn: "6 Aralık 2026, Pazar · 00:30–01:30" */
    fun timeLine(event: ImportedEvent): String? {
        val start = event.startTime ?: return null
        val end = event.endTime
        val range = if (end != null) "${start.format(TIME)}–${end.format(TIME)}" else start.format(TIME)
        return "${start.format(DATE)} · $range"
    }

    /** Zaman, yer, düzenleyen ve katılımcı satırları. Açıklama hariç. */
    fun infoLines(event: ImportedEvent): List<String> = buildList {
        timeLine(event)?.let { add(it) }
        event.location?.let { add("Yer: $it") }
        event.organizer?.let { add("Düzenleyen: $it") }
        if (event.attendees.isNotEmpty()) add("Katılımcılar: ${event.attendees.joinToString(", ")}")
    }
}
