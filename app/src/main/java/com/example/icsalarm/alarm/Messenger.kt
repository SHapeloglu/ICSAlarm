package com.example.icsalarm.alarm

import android.content.Context
import android.os.Build
import android.telephony.SmsManager
import com.example.icsalarm.AppLog
import com.example.icsalarm.model.EventDetails
import com.example.icsalarm.model.ImportedEvent

/** Toplantı bilgisini başka birine göndermek için. Şimdilik yalnızca SMS. */
object Messenger {

    enum class Channel { SMS }

    /** Birden çok etkinlik tek mesajda birleştirilir. */
    fun messageFor(events: List<ImportedEvent>): String = events.joinToString("\n\n") { e ->
        buildString {
            append("Toplantı: ").append(e.title)
            EventDetails.timeLine(e)?.let { append("\n").append(it) }
            e.location?.let { append("\nYer: ").append(it) }
            e.meetingLink?.let { append("\nBağlantı: ").append(it) }
        }
    }

    /** Rakamlar ve başındaki + korunur. */
    fun smsNumber(raw: String): String = raw.filter { it.isDigit() || it == '+' }

    /** SMS'i arka planda gönderir. Başarılıysa true döner. */
    @Suppress("DEPRECATION")
    fun sendSms(context: Context, number: String, text: String): Boolean = try {
        val sms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            SmsManager.getDefault()
        }
        sms.sendMultipartTextMessage(number, null, sms.divideMessage(text), null, null)
        AppLog.i(context, "SMS gönderildi: $number")
        true
    } catch (e: Exception) {
        AppLog.e(context, "SMS gönderilemedi: $number", e)
        false
    }
}
