package com.example.icsalarm

import android.app.Application

/** Beklenmeyen çökmeleri de log dosyasına kaydeder. */
class IcsAlarmApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            AppLog.e(this, "Çökme (${thread.name})", throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }
}
