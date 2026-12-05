package com.example.icsalarm.data

import android.content.Context
import com.example.icsalarm.model.ImportedEvent
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDateTime

/** İçe aktarılan etkinlikleri cihazda saklar (linkleri sonra açabilmek ve tekrar aktarımı önlemek için). */
class ImportStore(context: Context) {

    private val prefs = context.getSharedPreferences("imported_events", Context.MODE_PRIVATE)

    fun load(): List<ImportedEvent> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Yeni etkinlikleri UID'ye göre ekler/günceller. Geçmiş tek seferlik alarmlar temizlenir. */
    fun merge(incoming: List<ImportedEvent>): List<ImportedEvent> {
        val byUid = LinkedHashMap<String, ImportedEvent>()
        load().forEach { byUid[it.uid] = it }

        incoming.forEach { fresh ->
            val old = byUid[fresh.uid]
            // Saat değişmediyse "eklendi" durumu korunur
            val keepSent = old != null && old.sentToClock && old.alarmTime == fresh.alarmTime
            byUid[fresh.uid] = fresh.copy(sentToClock = keepSent)
        }

        val now = LocalDateTime.now()
        val merged = byUid.values
            .filter { it.isRepeating || it.alarmTime.isAfter(now) || it.sentToClock }
            .sortedBy { it.alarmTime }
        save(merged)
        return merged
    }

    fun markSent(uids: Set<String>) {
        save(load().map { if (it.uid in uids) it.copy(sentToClock = true) else it })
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
        .put("sentToClock", e.sentToClock)

    private fun fromJson(o: JSONObject): ImportedEvent {
        val days = o.getJSONArray("repeatDays")
        return ImportedEvent(
            uid = o.getString("uid"),
            title = o.getString("title"),
            alarmTime = LocalDateTime.parse(o.getString("alarmTime")),
            repeatDays = (0 until days.length()).map { DayOfWeek.valueOf(days.getString(it)) }.toSet(),
            meetingLink = if (o.isNull("meetingLink")) null else o.getString("meetingLink"),
            ruleNote = if (o.isNull("ruleNote")) null else o.getString("ruleNote"),
            sentToClock = o.optBoolean("sentToClock", false)
        )
    }

    private companion object {
        const val KEY = "events"
    }
}
