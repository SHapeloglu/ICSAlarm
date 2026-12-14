package com.example.icsalarm

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.icsalarm.data.SmsHistoryStore
import com.example.icsalarm.model.DeliveryStatus
import com.example.icsalarm.model.SentStatus
import com.example.icsalarm.model.SmsRecord
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Gönderilen SMS'lerin sonuçları: gönderildi, teslim edildi ya da hata. Paylaşılabilir. */
class SmsHistoryActivity : ComponentActivity() {

    private lateinit var store: SmsHistoryStore
    private var records by mutableStateOf<List<SmsRecord>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SmsHistoryStore(this)
        records = store.load()

        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    SmsHistoryScreen(records = records, onShare = ::share)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Teslim sonuçları arka planda geldiği için her açılışta yeniden okunur
        records = store.load()
    }

    private fun share() {
        if (records.isEmpty()) return
        val text = records.joinToString("\n\n") { line(it) }
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                "SMS geçmişini paylaş"
            )
        )
    }
}

private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.forLanguageTag("tr-TR"))

private fun whenText(r: SmsRecord): String =
    Instant.ofEpochMilli(r.sentAt).atZone(ZoneId.systemDefault()).format(DATE_FORMAT)

/** Sistemin hata kodunu okunur metne çevirir. Kodlar SmsManager.RESULT_ERROR_* sabitlerindendir. */
private fun errorText(code: Int?): String = when (code) {
    null -> ""
    1 -> " (genel hata)"
    2 -> " (telefonun radyosu kapalı)"
    3 -> " (mesaj verisi hatalı)"
    4 -> " (şebeke servisi yok)"
    else -> " (kod $code)"
}

private fun statusText(r: SmsRecord): String = when (r.sent) {
    SentStatus.PENDING -> "Gönderiliyor"
    SentStatus.FAILED -> "Gönderilemedi" + errorText(r.errorCode)
    SentStatus.SENT -> when (r.delivered) {
        DeliveryStatus.PENDING -> "Gönderildi · teslim bilgisi bekleniyor (operatör bildirmeyebilir)"
        DeliveryStatus.DELIVERED -> "Gönderildi · teslim edildi"
        DeliveryStatus.NOT_DELIVERED -> "Gönderildi · teslim edilemedi" + errorText(r.errorCode)
    }
}

private fun isProblem(r: SmsRecord): Boolean =
    r.sent == SentStatus.FAILED || r.delivered == DeliveryStatus.NOT_DELIVERED

private fun line(r: SmsRecord): String =
    "${whenText(r)} | ${r.source} | ${r.number} | ${statusText(r)} | ${r.message}"

@Composable
private fun SmsHistoryScreen(records: List<SmsRecord>, onShare: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("SMS geçmişi", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Her SMS denemesinin sonucu burada. Ertele ile tekrar çalan alarmlarda SMS gönderilmez.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        Row {
            OutlinedButton(onClick = onShare, enabled = records.isNotEmpty()) { Text("Paylaş") }
        }
        Spacer(Modifier.height(8.dp))

        if (records.isEmpty()) {
            Text("Henüz SMS gönderilmedi.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(records, key = { it.id }) { record -> RecordCard(record) }
            }
        }
    }
}

@Composable
private fun RecordCard(r: SmsRecord) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("${whenText(r)} · ${r.number}", style = MaterialTheme.typography.titleSmall)
            Text(r.source, style = MaterialTheme.typography.bodySmall)
            Text(
                statusText(r),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isProblem(r)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                r.message,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
