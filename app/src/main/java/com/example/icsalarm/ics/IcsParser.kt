package com.example.icsalarm.ics

import com.example.icsalarm.model.ImportedEvent
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/**
 * RFC 5545 (.ics) dosyasını okur ve [ImportedEvent] listesi üretir.
 * Android'e bağımlı değildir; birim testleri JVM üzerinde çalışır.
 */
object IcsParser {

    private val DT_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val URL_REGEX = Regex("""https?://[^\s<>"']+""")
    private val PREFERRED_HOSTS = listOf("meet.google.com", "teams.microsoft.com", "zoom.us")

    /** Outlook'un kullandığı Windows saat dilimi adları → IANA kimlikleri. */
    private val WINDOWS_ZONES = mapOf(
        "Turkey Standard Time" to "Europe/Istanbul",
        "W. Europe Standard Time" to "Europe/Berlin",
        "Central Europe Standard Time" to "Europe/Budapest",
        "Romance Standard Time" to "Europe/Paris",
        "GTB Standard Time" to "Europe/Bucharest",
        "FLE Standard Time" to "Europe/Kiev",
        "GMT Standard Time" to "Europe/London",
        "UTC" to "UTC"
    )

    private class Prop(val name: String, val params: Map<String, String>, val value: String)

    private class Component(val name: String) {
        val props = mutableListOf<Prop>()
        val alarms = mutableListOf<Component>()
        fun prop(name: String): Prop? = props.firstOrNull { it.name == name }
    }

    private class Recurrence(val days: Set<DayOfWeek>, val note: String?)

    /**
     * @param now bu zamandan önce kalan tek seferlik alarmlar atlanır
     * @param zone sonuçların yerel saat dilimi (genelde cihazın saat dilimi)
     */
    fun parse(
        text: String,
        now: LocalDateTime = LocalDateTime.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<ImportedEvent> {
        val stack = ArrayDeque<Component>()
        val events = mutableListOf<Component>()

        for (line in unfold(text.removePrefix("﻿"))) {
            val prop = parseLine(line) ?: continue
            when (prop.name) {
                "BEGIN" -> stack.addLast(Component(prop.value.trim().uppercase()))
                "END" -> {
                    val done = stack.removeLastOrNull() ?: continue
                    when (done.name) {
                        "VEVENT" -> events += done
                        "VALARM" -> stack.lastOrNull()?.takeIf { it.name == "VEVENT" }?.alarms?.add(done)
                    }
                }
                else -> stack.lastOrNull()?.props?.add(prop)
            }
        }

        return events
            .mapNotNull { toEvent(it, now, zone) }
            .sortedBy { it.alarmTime }
    }

    private fun toEvent(ev: Component, now: LocalDateTime, zone: ZoneId): ImportedEvent? {
        val dtStart = ev.prop("DTSTART") ?: return null
        // Tüm gün etkinlikleri (VALUE=DATE, örn. 20260612) şimdilik atlanır
        if (dtStart.value.trim().length == 8) return null

        val start = parseDateTime(dtStart, zone) ?: return null
        val end = ev.prop("DTEND")?.let { parseDateTime(it, zone) }
        // İlk geçerli VALARM tetikleyicisi; yoksa alarm etkinlik başlangıcında kurulur
        val alarm = ev.alarms.firstNotNullOfOrNull { triggerTime(it, start, end, zone) } ?: start

        val startLocal = start.toLocalDateTime()
        val alarmLocal = alarm.toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)

        // VALARM farklı bir güne düşürüyorsa BYDAY günleri aynı kadar kaydırılır
        val dayShift = ChronoUnit.DAYS.between(startLocal.toLocalDate(), alarmLocal.toLocalDate())
        val rec = recurrence(ev, dayShift, startLocal.dayOfWeek)

        if (rec.days.isEmpty() && alarmLocal.isBefore(now)) return null

        val title = unescape(ev.prop("SUMMARY")?.value.orEmpty())
            .replace('\n', ' ')
            .trim()
            .ifEmpty { "Etkinlik" }
        val uid = ev.prop("UID")?.value?.trim()?.ifEmpty { null } ?: "$title@$startLocal"
        val link = findMeetingLink(ev)

        return ImportedEvent(
            uid = uid,
            title = title,
            alarmTime = alarmLocal,
            repeatDays = rec.days,
            meetingLink = link,
            ruleNote = rec.note,
            startTime = startLocal,
            endTime = end?.toLocalDateTime(),
            // Konum çoğu zaman toplantı bağlantısıyla aynı; tekrar etmesin diye atlanır
            location = textValue(ev, "LOCATION")?.takeIf { it != link },
            organizer = ev.prop("ORGANIZER")?.let { personName(it) },
            attendees = ev.props.filter { it.name == "ATTENDEE" }.map { personName(it) },
            description = textValue(ev, "DESCRIPTION")
        )
    }

    /** Metin özelliğini çözülmüş ve boşluksuz olarak döndürür. */
    private fun textValue(ev: Component, name: String): String? =
        ev.prop(name)?.value?.let { unescape(it).trim() }?.ifEmpty { null }

    /** Kişi adını döndürür: önce CN parametresi, yoksa e-posta adresi. */
    private fun personName(p: Prop): String =
        p.params["CN"]?.trim()?.ifEmpty { null }
            ?: p.value.trim().replace(Regex("^mailto:", RegexOption.IGNORE_CASE), "")

    private fun triggerTime(
        alarm: Component,
        start: ZonedDateTime,
        end: ZonedDateTime?,
        zone: ZoneId
    ): ZonedDateTime? {
        val trigger = alarm.prop("TRIGGER") ?: return null
        val value = trigger.value.trim()
        return if (value.startsWith("P") || value.startsWith("-P") || value.startsWith("+P")) {
            val base = if (trigger.params["RELATED"] == "END") (end ?: start) else start
            val offset = runCatching { Duration.parse(value) }.getOrNull() ?: return null
            base.plus(offset)
        } else {
            // Mutlak zaman (VALUE=DATE-TIME)
            parseDateTime(trigger, zone)
        }
    }

    private fun recurrence(ev: Component, dayShift: Long, startDay: DayOfWeek): Recurrence {
        val rule = ev.prop("RRULE")?.value ?: return Recurrence(emptySet(), null)
        val parts = rule.split(';').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq > 0) part.substring(0, eq).uppercase() to part.substring(eq + 1).uppercase() else null
        }.toMap()

        val notes = mutableListOf<String>()
        val interval = parts["INTERVAL"]?.toIntOrNull() ?: 1
        if (parts.containsKey("COUNT") || parts.containsKey("UNTIL")) {
            notes += "Bitiş tarihi / tekrar sayısı aktarılamaz; alarm süresiz tekrarlar."
        }

        val days: Set<DayOfWeek> = when {
            interval != 1 -> {
                notes += "Aralıklı tekrar (INTERVAL) desteklenmiyor; tek seferlik alarm."
                emptySet()
            }
            parts["FREQ"] == "DAILY" -> DayOfWeek.values().toSet()
            parts["FREQ"] == "WEEKLY" -> {
                val byDay = parts["BYDAY"]?.split(',')?.mapNotNull { dayOf(it) }.orEmpty()
                (if (byDay.isEmpty()) listOf(startDay) else byDay)
                    .map { it.plus(dayShift) }
                    .toSet()
            }
            else -> {
                notes += "Bu tekrar türü desteklenmiyor; tek seferlik alarm."
                emptySet()
            }
        }
        return Recurrence(days, notes.joinToString(" ").ifEmpty { null })
    }

    private fun dayOf(code: String): DayOfWeek? = when (code.trim().takeLast(2)) {
        "MO" -> DayOfWeek.MONDAY
        "TU" -> DayOfWeek.TUESDAY
        "WE" -> DayOfWeek.WEDNESDAY
        "TH" -> DayOfWeek.THURSDAY
        "FR" -> DayOfWeek.FRIDAY
        "SA" -> DayOfWeek.SATURDAY
        "SU" -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun findMeetingLink(ev: Component): String? {
        val candidates = ev.props
            .filter {
                it.name == "URL" || it.name == "LOCATION" || it.name == "DESCRIPTION" ||
                    it.name == "CONFERENCE" || it.name.startsWith("X-")
            }
            .flatMap { p ->
                URL_REGEX.findAll(unescape(p.value))
                    .map { it.value.trimEnd('.', ',', ';', ')') }
                    .toList()
            }
        return candidates.firstOrNull { c -> PREFERRED_HOSTS.any { c.contains(it) } }
            ?: candidates.firstOrNull()
    }

    /** Satır katlamayı (CRLF + boşluk ile başlayan devam satırı) geri alır. */
    private fun unfold(text: String): List<String> {
        val lines = mutableListOf<String>()
        for (raw in text.split("\r\n", "\n", "\r")) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && lines.isNotEmpty()) {
                lines[lines.lastIndex] += raw.substring(1)
            } else if (raw.isNotBlank()) {
                lines += raw
            }
        }
        return lines
    }

    private fun parseLine(line: String): Prop? {
        val colon = line.indexOf(':')
        if (colon <= 0) return null
        val parts = line.substring(0, colon).split(';')
        val params = parts.drop(1).associate { p ->
            val eq = p.indexOf('=')
            if (eq < 0) (p.uppercase() to "")
            else (p.substring(0, eq).uppercase() to p.substring(eq + 1).trim('"'))
        }
        return Prop(parts[0].trim().uppercase(), params, line.substring(colon + 1))
    }

    private fun parseDateTime(p: Prop, zone: ZoneId): ZonedDateTime? {
        val raw = p.value.trim()
        return try {
            if (raw.endsWith("Z")) {
                LocalDateTime.parse(raw.dropLast(1), DT_FORMAT)
                    .atZone(ZoneOffset.UTC)
                    .withZoneSameInstant(zone)
            } else {
                LocalDateTime.parse(raw, DT_FORMAT)
                    .atZone(resolveZone(p.params["TZID"], zone))
                    .withZoneSameInstant(zone)
            }
        } catch (e: DateTimeParseException) {
            null
        }
    }

    private fun resolveZone(tzid: String?, fallback: ZoneId): ZoneId {
        if (tzid.isNullOrBlank()) return fallback
        val name = tzid.trim().removePrefix("/")
        return try {
            ZoneId.of(WINDOWS_ZONES[name] ?: name)
        } catch (e: DateTimeException) {
            fallback
        }
    }

    private fun unescape(v: String): String = v
        .replace("\\n", "\n", ignoreCase = true)
        .replace("\\,", ",")
        .replace("\\;", ";")
        .replace("\\\\", "\\")
}
