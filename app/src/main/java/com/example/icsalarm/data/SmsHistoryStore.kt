package com.example.icsalarm.data

import android.content.Context
import com.example.icsalarm.model.DeliveryStatus
import com.example.icsalarm.model.SentStatus
import com.example.icsalarm.model.SmsRecord
import org.json.JSONArray
import org.json.JSONObject

/** SMS geçmişini cihazda saklar. En yeni kayıtlar tutulur; eski olanlar silinir. */
class SmsHistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("sms_history", Context.MODE_PRIVATE)

    fun load(): List<SmsRecord> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun add(record: SmsRecord) = synchronized(LOCK) {
        val updated = (listOf(record) + load()).take(MAX_RECORDS)
        save(updated)
    }

    /** Kaydı günceller. Kayıt yoksa hiçbir şey yapmaz. */
    fun update(id: String, change: (SmsRecord) -> SmsRecord) = synchronized(LOCK) {
        val current = load()
        if (current.none { it.id == id }) return@synchronized
        save(current.map { if (it.id == id) change(it) else it })
    }

    fun clear() = synchronized(LOCK) {
        prefs.edit().remove(KEY).apply()
    }

    private fun save(items: List<SmsRecord>) {
        val arr = JSONArray()
        items.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private fun toJson(r: SmsRecord): JSONObject = JSONObject()
        .put("id", r.id)
        .put("sentAt", r.sentAt)
        .put("number", r.number)
        .put("source", r.source)
        .put("message", r.message)
        .put("sent", r.sent.name)
        .put("delivered", r.delivered.name)
        .put("errorCode", r.errorCode ?: JSONObject.NULL)

    private fun fromJson(o: JSONObject): SmsRecord = SmsRecord(
        id = o.getString("id"),
        sentAt = o.getLong("sentAt"),
        number = o.getString("number"),
        source = o.getString("source"),
        message = o.getString("message"),
        sent = SentStatus.valueOf(o.getString("sent")),
        delivered = DeliveryStatus.valueOf(o.getString("delivered")),
        errorCode = if (o.isNull("errorCode")) null else o.getInt("errorCode")
    )

    private companion object {
        const val KEY = "items"
        const val MAX_RECORDS = 300
        /** Gönderim alıcıları birden fazla thread'den yazabilir (alarm ve SMS sonucu alıcıları). */
        val LOCK = Any()
    }
}
