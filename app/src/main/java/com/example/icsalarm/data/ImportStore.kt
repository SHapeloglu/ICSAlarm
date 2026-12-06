package com.example.icsalarm.data

import android.content.Context
import com.example.icsalarm.model.ImportedEvent
import com.example.icsalarm.model.Reminder
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDateTime

/** Alarmları cihazda saklar. Kullanıcının etkin/kapalı, ses ve hatırlatma ayarları burada tutulur. */
class ImportStore(context: Context) {

    private val prefs = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)

    fun load(): List<ImportedEvent> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun get(uid: String): ImportedEvent? = load().firstOrNull { it.uid == uid }

    /**
     * Yeni etkinlikleri UID'ye göre ekler. Var olanların etkin durumu, ses, titreşim ve
     * hatırlatma ayarı korunur. Geçmiş alarmlar listeden çıkarılır.
     */
    fun merge(incoming: List<ImportedEvent>): List<ImportedEvent> {
        val byUid = LinkedHashMap<String, ImportedEvent>()
        load().forEach { byUid[it.uid] = it }

        incoming.forEach { fresh ->
            val old = byUid[fresh.uid]
            byUid[fresh.uid] = if (old == null) {
                fresh
            } else {
                fresh.copy(
                    enabled = old.enabled,
                    reminder = old.reminder,
                    soundUri = old.soundUri,
                    vibrate = old.vibrate,
                    smsNumber = old.smsNumber
                )
            }
        }

        val now = LocalDateTime.now()
        val merged = byUid.values
            .filter { it.alarmTime.isAfter(now) }
            .sortedBy { it.alarmTime }
        save(merged)
        return merged
    }

    fun update(uid: String, transform: (ImportedEvent) -> ImportedEvent): List<ImportedEvent> {
        val updated = load().map { if (it.uid == uid) transform(it) else it }
        save(updated)
        return updated
    }

    fun delete(uid: String): List<ImportedEvent> {
        val remaining = load().filter { it.uid != uid }
        save(remaining)
        return remaining
    }

    private fun save(events: List<ImportedEvent>) {
        val arr = JSONArray()
        events.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private fun toJson(e: ImportedEvent): JSONObject = JSONObject()
        .put("uid", e.uid)
        .put("title", e.title)
        .put("alarmTime", e.alarmTime.toString())
        .put("repeatDays", JSONArray(e.repeatDays.map { it.name }))
        .put("meetingLink", e.meetingLink ?: JSONObject.NULL)
        .put("ruleNote", e.ruleNote ?: JSONObject.NULL)
        .put("enabled", e.enabled)
        .put("reminderCount", e.reminder.count)
        .put("reminderInterval", e.reminder.intervalMinutes)
        .put("soundUri", e.soundUri ?: JSONObject.NULL)
        .put("vibrate", e.vibrate)
        .put("startTime", e.startTime?.toString() ?: JSONObject.NULL)
        .put("endTime", e.endTime?.toString() ?: JSONObject.NULL)
        .put("location", e.location ?: JSONObject.NULL)
        .put("organizer", e.organizer ?: JSONObject.NULL)
        .put("attendees", JSONArray(e.attendees))
        .put("description", e.description ?: JSONObject.NULL)
        .put("smsNumber", e.smsNumber ?: JSONObject.NULL)
        .put("ringForMe", e.ringForMe)

    private fun fromJson(o: JSONObject): ImportedEvent {
        val days = o.getJSONArray("repeatDays")
        val attendees = o.optJSONArray("attendees")
        return ImportedEvent(
            uid = o.getString("uid"),
            title = o.getString("title"),
            alarmTime = LocalDateTime.parse(o.getString("alarmTime")),
            repeatDays = (0 until days.length()).map { DayOfWeek.valueOf(days.getString(it)) }.toSet(),
            meetingLink = o.nullableString("meetingLink"),
            ruleNote = o.nullableString("ruleNote"),
            enabled = o.optBoolean("enabled", true),
            reminder = Reminder(
                count = o.optInt("reminderCount", 1),
                intervalMinutes = o.optInt("reminderInterval", 5)
            ),
            soundUri = o.nullableString("soundUri"),
            vibrate = o.optBoolean("vibrate", true),
            startTime = o.nullableString("startTime")?.let { LocalDateTime.parse(it) },
            endTime = o.nullableString("endTime")?.let { LocalDateTime.parse(it) },
            location = o.nullableString("location"),
            organizer = o.nullableString("organizer"),
            attendees = attendees?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }.orEmpty(),
            description = o.nullableString("description"),
            smsNumber = o.nullableString("smsNumber"),
            ringForMe = o.optBoolean("ringForMe", true)
        )
    }

    /** JSON'da null olabilen metin alanı; null değeri "null" metnine dönüşmez. */
    private fun JSONObject.nullableString(key: String): String? =
        if (isNull(key)) null else getString(key)

    private companion object {
        const val KEY = "events"
    }
}
