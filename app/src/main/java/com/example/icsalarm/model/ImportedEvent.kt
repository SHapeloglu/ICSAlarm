package com.example.icsalarm.model

import java.time.DayOfWeek
import java.time.LocalDateTime

/** .ics dosyasından üretilen bir alarm kaydı. */
data class ImportedEvent(
    val uid: String,
    val title: String,
    /** Cihazın yerel saatine çevrilmiş, ilk alarm zamanı. */
    val alarmTime: LocalDateTime,
    /** Boşsa tek seferlik alarm. İçe aktarmada tekrarlı etkinlikler tek seferlik olarak kaydedilir. */
    val repeatDays: Set<DayOfWeek>,
    val meetingLink: String?,
    /** Desteklenmeyen RRULE bileşenleri için kullanıcıya gösterilecek not. */
    val ruleNote: String?,
    /** Kapalıysa hiçbir hatırlatma kurulmaz. */
    val enabled: Boolean = true,
    /** Kaç alarm kurulacağı ve aralarındaki dakika. */
    val reminder: Reminder = Reminder(),
    /** Seçilen alarm sesi (content:// URI). Null ise varsayılan alarm sesi çalınır. */
    val soundUri: String? = null,
    /** Titreşim açık mı. */
    val vibrate: Boolean = true,
    /** Toplantının başlangıcı ve bitişi (alarm zamanından farklı olabilir). */
    val startTime: LocalDateTime? = null,
    val endTime: LocalDateTime? = null,
    /** Toplantı yeri (bağlantıdan farklıysa). */
    val location: String? = null,
    /** Düzenleyen kişi. */
    val organizer: String? = null,
    /** Katılımcıların ad veya e-posta listesi. */
    val attendees: List<String> = emptyList(),
    /** Toplantı açıklaması. */
    val description: String? = null,
    /** Her alarm çaldığında SMS gönderilecek numara. Null ise SMS gönderilmez. */
    val smsNumber: String? = null,
    /** False ise alarm bu telefonda çalmaz; yalnızca SMS gönderilir. */
    val ringForMe: Boolean = true
) {
    val isRepeating: Boolean get() = repeatDays.isNotEmpty()
}
