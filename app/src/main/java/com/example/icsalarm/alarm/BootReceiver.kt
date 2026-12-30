package com.example.icsalarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.icsalarm.data.ImportStore
import com.example.icsalarm.data.PeriodicSmsStore

/**
 * Telefon açılınca, uygulama güncellenince ve saat ya da saat dilimi değişince alarmları yeniden kurar.
 * Sistem bu durumlarda kurulu alarmları temizleyebilir ya da yanlış zamana taşıyabilir.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in RESCHEDULE_ACTIONS) return
        AlarmScheduler.scheduleAll(context, ImportStore(context).load())
        PeriodicSmsScheduler.scheduleAll(context, PeriodicSmsStore(context).load())
    }

    private companion object {
        val RESCHEDULE_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
    }
}
