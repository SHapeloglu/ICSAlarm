package com.example.icsalarm.data

import android.content.Context
import com.example.icsalarm.model.PeriodicSms
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek

/** Periyodik kayıtları cihazda saklar. */
class PeriodicSmsStore(context: Context) {

    private val prefs = context.getSharedPreferences("periodic_sms", Context.MODE_PRIVATE)

    fun load(): List<PeriodicSms> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun get(id: String): PeriodicSms? = load().firstOrNull { it.id == id }

    fun save(items: List<PeriodicSms>) {
        val arr = JSONArray()
        items.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private fun toJson(p: PeriodicSms): JSONObject = JSONObject()
        .put("id", p.id)
        .put("message", p.message)
        .put("number", p.number ?: JSONObject.NULL)
        .put("ringForMe", p.ringForMe)
        .put("hour", p.hour)
        .put("minute", p.minute)
        .put("days", JSONArray(p.days.map { it.name }))
        .put("enabled", p.enabled)

    private fun fromJson(o: JSONObject): PeriodicSms {
        val days = o.getJSONArray("days")
        return PeriodicSms(
            id = o.getString("id"),
            message = o.getString("message"),
            number = if (o.isNull("number")) null else o.getString("number"),
            ringForMe = o.optBoolean("ringForMe", true),
            hour = o.getInt("hour"),
            minute = o.getInt("minute"),
            days = (0 until days.length()).map { DayOfWeek.valueOf(days.getString(it)) }.toSet(),
            enabled = o.optBoolean("enabled", true)
        )
    }

    private companion object {
        const val KEY = "items"
    }
}
