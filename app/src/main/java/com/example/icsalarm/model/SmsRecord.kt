package com.example.icsalarm.model

/** Gönderilen her SMS'in kaydı: ne zaman, kime, neden ve sonuç. */
data class SmsRecord(
    val id: String,
    /** Gönderim denemesinin zamanı (epoch milisaniye). */
    val sentAt: Long,
    val number: String,
    /** Gönderimi tetikleyen şey: "Toplantı alarmı" ya da "Periyodik hatırlatma". */
    val source: String,
    val message: String,
    val sent: SentStatus,
    val delivered: DeliveryStatus,
    /** Sistemin verdiği hata kodu; başarısız gönderimlerde doludur. */
    val errorCode: Int? = null
)

enum class SentStatus { PENDING, SENT, FAILED }

enum class DeliveryStatus { PENDING, DELIVERED, NOT_DELIVERED }
