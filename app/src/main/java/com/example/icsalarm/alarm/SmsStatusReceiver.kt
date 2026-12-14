package com.example.icsalarm.alarm

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.icsalarm.data.SmsHistoryStore
import com.example.icsalarm.model.DeliveryStatus
import com.example.icsalarm.model.SentStatus

/**
 * SMS gönderildiğinde ve teslim edildiğinde sistemden gelen sonucu geçmiş kaydına işler.
 * Çok parçalı mesajlarda bir parça hata verirse kayıt başarısız kalır.
 */
class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val ok = resultCode == Activity.RESULT_OK
        val store = SmsHistoryStore(context)

        when (intent.action) {
            ACTION_SENT -> store.update(id) { record ->
                when {
                    !ok -> record.copy(sent = SentStatus.FAILED, errorCode = resultCode)
                    record.sent == SentStatus.FAILED -> record
                    else -> record.copy(sent = SentStatus.SENT)
                }
            }
            ACTION_DELIVERED -> store.update(id) { record ->
                when {
                    !ok -> record.copy(delivered = DeliveryStatus.NOT_DELIVERED, errorCode = resultCode)
                    record.delivered == DeliveryStatus.NOT_DELIVERED -> record
                    else -> record.copy(delivered = DeliveryStatus.DELIVERED)
                }
            }
        }
    }

    companion object {
        const val ACTION_SENT = "com.example.icsalarm.action.SMS_SENT"
        const val ACTION_DELIVERED = "com.example.icsalarm.action.SMS_DELIVERED"
        const val EXTRA_ID = "sms_id"
    }
}
