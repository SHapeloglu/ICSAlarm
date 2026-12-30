package com.example.icsalarm.alarm

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.SmsManager
import com.example.icsalarm.AppLog
import com.example.icsalarm.data.SmsHistoryStore
import com.example.icsalarm.model.DeliveryStatus
import com.example.icsalarm.model.EventDetails
import com.example.icsalarm.model.ImportedEvent
import com.example.icsalarm.model.SentStatus
import com.example.icsalarm.model.SmsRecord
import java.util.UUID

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

    /**
     * SMS'i arka planda gönderir ve geçmişe kaydeder. Gönderim ve teslim sonucu, sistem bildirdiğinde
     * [SmsStatusReceiver] tarafından aynı kayda işlenir. Gönderim isteği verilebilirse true döner.
     */
    @Suppress("DEPRECATION")
    fun sendSms(context: Context, number: String, text: String, source: String): Boolean {
        val id = UUID.randomUUID().toString()
        val store = SmsHistoryStore(context)
        store.add(
            SmsRecord(
                id = id,
                sentAt = System.currentTimeMillis(),
                number = number,
                source = source,
                message = text,
                sent = SentStatus.PENDING,
                delivered = DeliveryStatus.PENDING
            )
        )
        return try {
            val sms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            val parts = sms.divideMessage(text)
            val sentIntents = ArrayList<PendingIntent>(parts.size)
            val deliveredIntents = ArrayList<PendingIntent>(parts.size)
            for (index in parts.indices) {
                sentIntents.add(statusIntent(context, id, SmsStatusReceiver.ACTION_SENT, index))
                deliveredIntents.add(statusIntent(context, id, SmsStatusReceiver.ACTION_DELIVERED, index))
            }
            sms.sendMultipartTextMessage(number, null, parts, sentIntents, deliveredIntents)
            AppLog.i(context, "SMS gönderim isteği verildi: $number ($source)")
            true
        } catch (e: Exception) {
            AppLog.e(context, "SMS gönderilemedi: $number", e)
            store.update(id) { it.copy(sent = SentStatus.FAILED, delivered = DeliveryStatus.NOT_DELIVERED) }
            false
        }
    }

    private fun statusIntent(context: Context, id: String, action: String, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            "$action#$id#$index".hashCode(),
            Intent(context, SmsStatusReceiver::class.java)
                .setAction(action)
                .putExtra(SmsStatusReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
