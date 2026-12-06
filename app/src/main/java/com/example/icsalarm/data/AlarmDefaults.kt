package com.example.icsalarm.data

import android.content.Context

/** Yeni eklenen alarmlar için varsayılan ses ve titreşim ayarı. */
class AlarmDefaults(context: Context) {

    private val prefs = context.getSharedPreferences("alarm_defaults", Context.MODE_PRIVATE)

    /** Varsayılan zil sesi (content:// URI). Null ise sistemin varsayılan alarm sesi çalınır. */
    var soundUri: String?
        get() = prefs.getString(KEY_SOUND, null)
        set(value) {
            prefs.edit().putString(KEY_SOUND, value).apply()
        }

    /** Varsayılan titreşim durumu. */
    var vibrate: Boolean
        get() = prefs.getBoolean(KEY_VIBRATE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_VIBRATE, value).apply()
        }

    private companion object {
        const val KEY_SOUND = "sound"
        const val KEY_VIBRATE = "vibrate"
    }
}
