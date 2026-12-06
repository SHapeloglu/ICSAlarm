package com.example.icsalarm

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.icsalarm.alarm.Messenger
import com.example.icsalarm.alarm.PeriodicSmsScheduler
import com.example.icsalarm.data.PeriodicSmsStore
import com.example.icsalarm.model.PeriodicSms
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

/** Periyodik kayıt listesi ve yeni kayıt formu: kendi alarmınız, başkasına SMS ya da ikisi birden. */
class PeriodicSmsActivity : ComponentActivity() {

    private lateinit var store: PeriodicSmsStore
    private var items by mutableStateOf<List<PeriodicSms>>(emptyList())
    private var message by mutableStateOf<String?>(null)
    /** Formda rehberden seçilen SMS alıcısı. */
    private var pickedNumber by mutableStateOf<String?>(null)
    /** Düzenlenen kayıt; null ise form yeni kayıt içindir. */
    private var editing by mutableStateOf<PeriodicSms?>(null)

    private val contactPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val number = if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let { readPhone(it) } else null
        if (number != null) pickedNumber = Messenger.smsNumber(number) else message = "Kişi seçilmedi."
    }

    private val smsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message = "SMS izni verilmedi; SMS gönderilemez."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PeriodicSmsStore(this)
        items = store.load()

        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    PeriodicScreen(
                        entries = items,
                        message = message,
                        pickedNumber = pickedNumber,
                        onPickContact = ::pickContact,
                        onSave = ::save,
                        editing = editing,
                        onEdit = ::startEdit,
                        onCancelEdit = ::cancelEdit,
                        onToggle = ::toggle,
                        onDelete = ::delete
                    )
                }
            }
        }
    }

    private fun pickContact() {
        try {
            contactPicker.launch(
                Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE)
            )
        } catch (e: ActivityNotFoundException) {
            message = "Rehber uygulaması açılamadı."
        }
    }

    private fun readPhone(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

    /** Formu doğrular, kaydeder ve zamanlamayı kurar. Başarılıysa true döner. */
    private fun save(
        text: String,
        hour: Int,
        minute: Int,
        days: Set<DayOfWeek>,
        ringForMe: Boolean,
        sendSms: Boolean
    ): Boolean {
        val number = if (sendSms) pickedNumber else null
        when {
            text.isBlank() -> {
                message = "Metin boş olamaz."
                return false
            }
            days.isEmpty() -> {
                message = "En az bir gün seçin."
                return false
            }
            !ringForMe && !sendSms -> {
                message = "Bana alarm ya da SMS seçin."
                return false
            }
            sendSms && number == null -> {
                message = "Önce alıcıyı rehberden seçin."
                return false
            }
        }

        val current = editing
        val item = if (current != null) {
            // Düzenleme: aynı kayıt güncellenir, açık/kapalı durumu korunur
            current.copy(
                message = text.trim(),
                number = number,
                ringForMe = ringForMe,
                hour = hour,
                minute = minute,
                days = days
            )
        } else {
            PeriodicSms(
                id = UUID.randomUUID().toString(),
                message = text.trim(),
                number = number,
                ringForMe = ringForMe,
                hour = hour,
                minute = minute,
                days = days,
                enabled = true
            )
        }
        items = if (current != null) {
            items.map { if (it.id == current.id) item else it }
        } else {
            items + item
        }
        store.save(items)
        editing = null
        PeriodicSmsScheduler.schedule(this, item)
        pickedNumber = null
        message = "Kaydedildi."

        if (sendSms && checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            smsPermission.launch(Manifest.permission.SEND_SMS)
        }
        return true
    }

    private fun startEdit(item: PeriodicSms) {
        editing = item
        pickedNumber = item.number
        message = "Düzenleniyor."
    }

    private fun cancelEdit() {
        editing = null
        pickedNumber = null
    }

    private fun toggle(id: String, on: Boolean) {
        val updated = items.map { if (it.id == id) it.copy(enabled = on) else it }
        items = updated
        store.save(updated)
        updated.firstOrNull { it.id == id }?.let { PeriodicSmsScheduler.schedule(this, it) }
    }

    private fun delete(id: String) {
        PeriodicSmsScheduler.cancel(this, id)
        items = items.filter { it.id != id }
        store.save(items)
        message = "Silindi."
    }
}

@Composable
private fun PeriodicScreen(
    entries: List<PeriodicSms>,
    message: String?,
    pickedNumber: String?,
    onPickContact: () -> Unit,
    onSave: (String, Int, Int, Set<DayOfWeek>, Boolean, Boolean) -> Boolean,
    editing: PeriodicSms?,
    onEdit: (PeriodicSms) -> Unit,
    onCancelEdit: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit
) {
    var showForm by remember { mutableStateOf(false) }
    // Düzenlenen kayda göre form değerleri baştan dolar; yeni kayıtta varsayılanlar
    val key = editing?.id
    var text by remember(key) { mutableStateOf(editing?.message ?: "") }
    var hour by remember(key) { mutableStateOf(editing?.hour ?: 17) }
    var minute by remember(key) { mutableStateOf(editing?.minute ?: 0) }
    var days by remember(key) { mutableStateOf(editing?.days ?: WORK_DAYS) }
    var ringForMe by remember(key) { mutableStateOf(editing?.ringForMe ?: true) }
    var sendSms by remember(key) { mutableStateOf(editing?.number != null) }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("Periyodik hatırlatma", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Seçilen günlerde, belirlediğiniz saatte alarm çalar ve/veya başkasına SMS gider.",
            style = MaterialTheme.typography.bodySmall
        )
        message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(12.dp))

        val formOpen = showForm || editing != null
        if (!formOpen) {
            Button(onClick = { showForm = true }) { Text("Yeni periyodik kayıt") }
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Metin (alarm başlığı / SMS)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    Spacer(Modifier.height(8.dp))
                    SwitchRow("Bu telefonda alarm çalsın", ringForMe) { ringForMe = it }
                    SwitchRow("Başkasına SMS gönderilsin", sendSms) { sendSms = it }
                    if (sendSms) {
                        OutlinedButton(onClick = onPickContact, modifier = Modifier.fillMaxWidth()) {
                            Text(pickedNumber?.let { "Alıcı: $it" } ?: "Alıcıyı rehberden seç")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    NumberStepper("Saat", hour, 0..23, 1) { hour = it }
                    NumberStepper("Dakika", minute, 0..55, 5) { minute = it }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        WEEK_ORDER.forEach { day ->
                            FilterChip(
                                selected = day in days,
                                onClick = { days = if (day in days) days - day else days + day },
                                label = { Text(dayLabel(day)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            if (onSave(text, hour, minute, days, ringForMe, sendSms)) {
                                text = ""
                                showForm = false
                            }
                        }) { Text(if (editing != null) "Güncelle" else "Kaydet") }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = {
                            showForm = false
                            onCancelEdit()
                        }) { Text("Vazgeç") }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(entries, key = { it.id }) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "%02d:%02d".format(item.hour, item.minute),
                                style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = item.enabled, onCheckedChange = { onToggle(item.id, it) })
                        }
                        Text(
                            WEEK_ORDER.filter { it in item.days }.joinToString(" ") { dayLabel(it) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val kinds = buildList {
                            if (item.ringForMe) add("Alarm")
                            item.number?.let { add("SMS → $it") }
                        }.joinToString(" · ")
                        Text(kinds, style = MaterialTheme.typography.bodySmall)
                        Text(item.message, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                        Row {
                            TextButton(onClick = { onEdit(item) }) { Text("Düzenle") }
                            TextButton(onClick = { onDelete(item.id) }) { Text("Sil") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun NumberStepper(label: String, value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value > range.first
        ) { Text("−") }
        Text("%02d".format(value), style = MaterialTheme.typography.bodyLarge)
        TextButton(
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value < range.last
        ) { Text("+") }
    }
}

private val WEEK_ORDER: List<DayOfWeek> = listOf(
    DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY
)

private val WORK_DAYS: Set<DayOfWeek> = setOf(
    DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
)

private fun dayLabel(day: DayOfWeek): String =
    day.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("tr"))
