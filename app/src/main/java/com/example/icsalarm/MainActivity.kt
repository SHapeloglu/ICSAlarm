package com.example.icsalarm

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.icsalarm.clock.ClockAlarmBridge
import com.example.icsalarm.data.ImportStore
import com.example.icsalarm.ics.IcsParser
import com.example.icsalarm.model.ImportedEvent
import com.example.icsalarm.model.Reminder
import com.example.icsalarm.model.ReminderPlan
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var store: ImportStore
    private var events by mutableStateOf<List<ImportedEvent>>(emptyList())
    private var message by mutableStateOf<String?>(null)

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ImportStore(this)
        events = store.load()

        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    ImportScreen(
                        events = events,
                        message = message,
                        onPick = { pickFile.launch(arrayOf("text/calendar", "*/*")) },
                        onOpenLink = ::openLink,
                        onSendSelected = ::sendToClock,
                        onOpenSettings = ::openAppSettings
                    )
                }
            }
        }
        handleIncoming(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncoming(incoming: Intent?) {
        val action = incoming?.action
        val uri: Uri? = when (action) {
            Intent.ACTION_VIEW -> incoming?.data
            Intent.ACTION_SEND -> incoming?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri != null) importUri(uri)
    }

    private fun importUri(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        } catch (e: Exception) {
            null
        }
        if (text.isNullOrBlank()) {
            message = "Dosya okunamadı."
            return
        }

        val parsed = IcsParser.parse(text)
        if (parsed.isEmpty()) {
            message = "Eklenebilir etkinlik bulunamadı. Tüm gün ve geçmiş tek seferlik etkinlikler atlanır."
            return
        }
        events = store.merge(parsed)
        message = "${parsed.size} etkinlik içe aktarıldı."
    }

    /** Her etkinlik için seçilen alarm sayısı ve aralığıyla saat uygulamasına alarm gönderir. */
    private fun sendToClock(plan: List<Pair<ImportedEvent, Reminder>>) {
        if (!ClockAlarmBridge.isAvailable(this)) {
            message = "Bu cihazda alarm uygulaması bulunamadı."
            return
        }

        val sentUids = mutableSetOf<String>()
        var alarmCount = 0
        for ((event, reminder) in plan) {
            for (intent in ClockAlarmBridge.buildIntents(event, reminder)) {
                try {
                    startActivity(intent)
                    alarmCount++
                    sentUids += event.uid
                } catch (e: ActivityNotFoundException) {
                    // Bu alarm gönderilemedi; diğerlerine devam et
                }
            }
        }

        store.markSent(sentUids)
        events = store.load()
        message = "$alarmCount alarm saat uygulamasına gönderildi. Saat uygulamasında kontrol edin."
    }

    /** Uygulamanın ayar sayfası; .ics için varsayılan uygulama, kullanıcı tarafından buradan ya da "Birlikte aç → Her zaman" ile seçilir. */
    private fun openAppSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: ActivityNotFoundException) {
            message = "Ayarlar sayfası açılamadı."
        }
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            message = "Bağlantı açılamadı."
        }
    }
}

@Composable
private fun ImportScreen(
    events: List<ImportedEvent>,
    message: String?,
    onPick: () -> Unit,
    onOpenLink: (String) -> Unit,
    onSendSelected: (List<Pair<ImportedEvent, Reminder>>) -> Unit,
    onOpenSettings: () -> Unit
) {
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var reminders by remember { mutableStateOf<Map<String, Reminder>>(emptyMap()) }

    // Yeni liste geldiğinde bekleyen (henüz gönderilmemiş) etkinlikler varsayılan seçili olur
    LaunchedEffect(events) {
        selected = events.filter { !it.sentToClock }.map { it.uid }.toSet()
    }

    fun reminderFor(event: ImportedEvent): Reminder = reminders[event.uid] ?: Reminder()

    val plan = events
        .filter { it.uid in selected && !it.sentToClock }
        .map { it to reminderFor(it) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("ICS'ten alarm ekle", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))

        Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
            Text("ICS dosyası seç")
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Telefondaki .ics dosyasına dokunun → \"Birlikte aç\" → ICS Alarm → \"Her zaman\". " +
                "Değiştirmek için aşağıdaki ayarlardan varsayılanı kaldırabilirsiniz.",
            style = MaterialTheme.typography.bodySmall
        )
        TextButton(onClick = onOpenSettings) {
            Text("Uygulama ayarlarını aç")
        }

        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(12.dp))

        if (events.isEmpty()) {
            Text(
                "Henüz etkinlik yok. Bir .ics dosyası seçin veya bu uygulamayla açın.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(events, key = { it.uid }) { event ->
                EventRow(
                    event = event,
                    checked = event.uid in selected,
                    reminder = reminderFor(event),
                    onCheckedChange = { on ->
                        selected = if (on) selected + event.uid else selected - event.uid
                    },
                    onReminderChange = { r -> reminders = reminders + (event.uid to r) },
                    onOpenLink = onOpenLink
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onSendSelected(plan) },
            enabled = plan.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Seçilenleri saat uygulamasına ekle (${plan.size})")
        }
    }
}

@Composable
private fun EventRow(
    event: ImportedEvent,
    checked: Boolean,
    reminder: Reminder,
    onCheckedChange: (Boolean) -> Unit,
    onReminderChange: (Reminder) -> Unit,
    onOpenLink: (String) -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = !event.sentToClock
            )
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(event.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Alarm: " + event.alarmTime.format(DATE_FORMAT),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(repeatLabel(event), style = MaterialTheme.typography.bodySmall)
                if (event.sentToClock) {
                    Text("Saat uygulamasına eklendi", style = MaterialTheme.typography.bodySmall)
                }
                event.ruleNote?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(6.dp))
                Stepper(
                    label = "Alarm sayısı",
                    value = reminder.count,
                    range = Reminder.COUNT_RANGE,
                    step = 1,
                    onChange = { onReminderChange(reminder.copy(count = it)) }
                )
                Stepper(
                    label = "Aralık (dk)",
                    value = reminder.intervalMinutes,
                    range = Reminder.INTERVAL_RANGE,
                    step = 1,
                    onChange = { onReminderChange(reminder.copy(intervalMinutes = it)) }
                )

                if (reminder.count > 1) {
                    val times = ReminderPlan.alarmTimes(event.alarmTime, reminder)
                        .joinToString(", ") { it.format(TIME_FORMAT) }
                    Text("Kurulacak alarmlar: $times", style = MaterialTheme.typography.bodySmall)
                }
            }
            event.meetingLink?.let { link ->
                TextButton(onClick = { onOpenLink(link) }) {
                    Text("Linki aç")
                }
            }
        }
    }
}

@Composable
private fun Stepper(
    label: String,
    value: Int,
    range: IntRange,
    step: Int,
    onChange: (Int) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        TextButton(
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value > range.first
        ) { Text("−") }
        Text("$value", style = MaterialTheme.typography.bodyMedium)
        TextButton(
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value < range.last
        ) { Text("+") }
    }
}

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.forLanguageTag("tr"))
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun repeatLabel(event: ImportedEvent): String = when {
    !event.isRepeating -> "Tek seferlik"
    event.repeatDays.size == 7 -> "Her gün"
    else -> "Tekrar: " + DayOfWeek.values()
        .filter { it in event.repeatDays }
        .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("tr")) }
}
