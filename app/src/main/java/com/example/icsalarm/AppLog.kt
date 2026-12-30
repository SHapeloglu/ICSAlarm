package com.example.icsalarm

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Uygulama olaylarını ve hataları Download/icsalarm.log dosyasına yazar.
 * Son yazma hatası [lastError] içinde tutulur ve ekranda gösterilir.
 */
object AppLog {

    private const val TAG = "IcsAlarm"
    private const val FILE_NAME = "icsalarm.log"
    private const val RELATIVE_PATH = "Download/"
    private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

    /** Son log yazma hatası; başarılı yazmada null olur. */
    @Volatile
    var lastError: String? = null
        private set

    fun i(context: Context, message: String) = write(context, "INFO", message, null)

    fun e(context: Context, message: String, throwable: Throwable? = null) =
        write(context, "ERROR", message, throwable)

    @Synchronized
    private fun write(context: Context, level: String, message: String, throwable: Throwable?) {
        if (throwable != null) Log.e(TAG, message, throwable) else Log.i(TAG, message)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return

        try {
            val line = buildString {
                append(LocalDateTime.now().format(FORMAT)).append(' ')
                append(level).append(' ').append(message).append('\n')
                if (throwable != null) append(Log.getStackTraceString(throwable)).append('\n')
            }
            if (appendToFile(line)) {
                lastError = null
                return
            }

            val resolver = context.contentResolver
            val uri = findOrCreate(context) ?: throw IllegalStateException("MediaStore kaydı oluşturulamadı")

            // Mevcut içeriği okuyup başa ekleyerek yeniden yazıyoruz (append modu bazı cihazlarda çalışmıyor)
            val previous = resolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            val out = resolver.openOutputStream(uri, "w")
                ?: throw IllegalStateException("dosya yazma akışı açılamadı")
            out.use {
                it.write(previous)
                it.write(line.toByteArray(Charsets.UTF_8))
            }
            lastError = null
        } catch (ex: Exception) {
            lastError = "${ex.javaClass.simpleName}: ${ex.message}"
            Log.e(TAG, "log dosyasına yazılamadı", ex)
        }
    }

    /**
     * "Tüm dosyalara erişim" izni varsa Download/icsalarm.log dosyasına doğrudan ekler.
     * İzin yoksa false döner ve MediaStore yolu kullanılır.
     */
    private fun appendToFile(line: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !Environment.isExternalStorageManager()) return false
        val dir = File(Environment.getExternalStorageDirectory(), "Download")
        dir.mkdirs()
        File(dir, FILE_NAME).appendText(line, Charsets.UTF_8)
        return true
    }

    /** Tüm dosyalara erişim izni verilmiş mi (Android 11+). */
    fun hasFileAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    private fun findOrCreate(context: Context): Uri? {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI

        // Yalnızca ada göre ara: yol farkı yüzünden var olan kaydı kaçırıp aynı adı tekrar eklemeye çalışmayalım
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ?"
        resolver.query(
            collection,
            arrayOf(MediaStore.Downloads._ID),
            selection,
            arrayOf(FILE_NAME),
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) return ContentUris.withAppendedId(collection, cursor.getLong(0))
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_PATH)
        }
        return resolver.insert(collection, values)
    }
}
