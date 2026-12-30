package com.example.icsalarm.alarm

import android.content.Context
import android.os.PowerManager

/**
 * Alarm alıcısından çalma servisi başlayana kadar cihazı uyanık tutar.
 *
 * AlarmManager telefonu yalnızca alıcı çalışırken uyandırır. Servis başlatma asenkron olduğu için
 * araya Doze girebilir ve alarm kaybolabilir. Kilit zaman aşımına sahip olduğu için servis hiç
 * başlamasa bile pil uzun süre boşalmaz. Kilit referans sayılmaz: ikinci alarm yalnızca süreyi uzatır.
 */
object AlarmWakeLock {

    private const val TIMEOUT_MILLIS = 60_000L

    private var lock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquire(context: Context) {
        val current = lock ?: context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "icsalarm:ring")
            .apply { setReferenceCounted(false) }
            .also { lock = it }
        current.acquire(TIMEOUT_MILLIS)
    }

    @Synchronized
    fun release() {
        lock?.let { if (it.isHeld) it.release() }
    }
}
