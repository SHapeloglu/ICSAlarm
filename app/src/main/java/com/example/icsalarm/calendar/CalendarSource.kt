package com.example.icsalarm.calendar

import android.content.Context
import android.provider.CalendarContract
import com.example.icsalarm.model.ImportedEvent
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Telefondaki takvimden okunan tek bir etkinlik örneği (tekrarlı etkinliğin her oluşumu ayrı satırdır). */
internal data class CalendarRow(
    val eventId: Long,
    val beginMillis: Long,
    val endMillis: Long?,
    val title: String?,
    val description: String?,
    val location: String?,
    val allDay: Boolean
)

/**
 * Telefondaki takvim sağlayıcısından yaklaşan toplantıları okur. Salt okunur; takvime yazmaz.
 * İzin (READ_CALENDAR) çağıran tarafta alınmalıdır.
 */
object CalendarSource {

    private val PROJECTION = arrayOf(
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.DESCRIPTION,
        CalendarContract.Instances.EVENT_LOCATION,
        CalendarContract.Instances.ALL_DAY
    )

    /** Şu andan itibaren [days] gün içindeki zamanlı etkinlikleri alarm kaydı olarak döndürür. */
    fun upcoming(context: Context, now: LocalDateTime = LocalDateTime.now(), days: Long = 14): List<ImportedEvent> {
        val zone = ZoneId.systemDefault()
        val from = now.atZone(zone).toInstant().toEpochMilli()
        val to = now.plusDays(days).atZone(zone).toInstant().toEpochMilli()

        val rows = mutableListOf<CalendarRow>()
        CalendarContract.Instances.query(context.contentResolver, PROJECTION, from, to)?.use { c ->
            while (c.moveToNext()) {
                rows += CalendarRow(
                    eventId = c.getLong(0),
                    beginMillis = c.getLong(1),
                    endMillis = if (c.isNull(2)) null else c.getLong(2),
                    title = c.getString(3),
                    description = c.getString(4),
                    location = c.getString(5),
                    allDay = c.getInt(6) == 1
                )
            }
        }
        return rows.mapNotNull { toImported(it, now, zone) }.sortedBy { it.alarmTime }
    }

    /**
     * Bir takvim satırını alarm kaydına çevirir. Tüm gün etkinlikleri ve geçmiş zamanlar atlanır.
     * Alarm, etkinlik başlangıcında kurulur (ICS'te VALARM yoksa olduğu gibi).
     */
    internal fun toImported(row: CalendarRow, now: LocalDateTime, zone: ZoneId): ImportedEvent? {
        if (row.allDay) return null
        val start = Instant.ofEpochMilli(row.beginMillis).atZone(zone).toLocalDateTime()
            .truncatedTo(ChronoUnit.MINUTES)
        if (start.isBefore(now)) return null

        val end = row.endMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
        val title = row.title?.trim()?.replace('\n', ' ')?.takeIf { it.isNotEmpty() } ?: "Etkinlik"
        val link = findLink(row.description) ?: findLink(row.location)

        return ImportedEvent(
            // Aynı etkinliğin tekrarlı her oluşumu farklı alarm olduğu için başlangıç zamanı da UID'ye girer
            uid = "cal-${row.eventId}-${row.beginMillis}",
            title = title,
            alarmTime = start,
            repeatDays = emptySet(),
            meetingLink = link,
            ruleNote = null,
            startTime = start,
            endTime = end,
            location = row.location?.trim()?.takeIf { it.isNotEmpty() && it != link },
            description = row.description?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private val URL_REGEX = Regex("""https?://[^\s<>"]+""")

    private fun findLink(text: String?): String? = text?.let { URL_REGEX.find(it)?.value }
}
