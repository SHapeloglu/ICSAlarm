package com.example.icsalarm

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.ContactsContract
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.icsalarm.alarm.AlarmScheduler
import com.example.icsalarm.alarm.Messenger
import com.example.icsalarm.calendar.CalendarSource
import com.example.icsalarm.data.AlarmDefaults
import com.example.icsalarm.data.ImportStore
import com.example.icsalarm.ics.IcsParser
import com.example.icsalarm.model.EventDetails
import com.example.icsalarm.model.ImportedEvent
import com.example.icsalarm.model.Reminder
import com.example.icsalarm.model.ReminderPlan
import com.example.icsalarm.model.Schedule
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Zil seçici varsayılan ses için açıldığında kullanılan sahte alarm kimliği. */
private const val DEFAULT_TARGET = "__default__"

class MainActivity : ComponentActivity() {

    private lateinit var store: ImportStore
    private lateinit var defaults: AlarmDefaults
    private var defaultSound by mutableStateOf<String?>(null)
    private var defaultVibrate by mutableStateOf(true)
    private var events by mutableStateOf<List<ImportedEvent>>(emptyList())
    private var message by mutableStateOf<String?>(null)
    /** Log dosyası için tüm dosyalara erişim izni var mı. Ayarlardan dönünce yenilenir. */
    private var logAccess by mutableStateOf(true)

    /** Pil kısıtlaması kaldırılmış mı. Alarmın gecikmemesi için; ayarlardan dönünce yenilenir. */
    private var batteryUnrestricted by mutableStateOf(true)
    /** İçe aktarılan etkinlikler; kime gönderileceği seçilene kadar dialogda bekler. */
    private var importChoice by mutableStateOf<List<ImportedEvent>?>(null)
    /** Rehberden kişi seçilecek kanal ve etkinlikler. */
    private var contactFor: Pair<Messenger.Channel, List<ImportedEvent>>? = null

    /** Zil sesi seçilen alarmın uid'si. Seçici kapandığında kullanılır. */
    private var soundTargetUid: String? = null

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importUri(uri)
    }

    private val ringtonePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uid = soundTargetUid
        soundTargetUid = null
        if (uid == null || result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val picked = pickedRingtone(result.data)?.toString()
        if (uid == DEFAULT_TARGET) {
            defaults.soundUri = picked
            defaultSound = picked
            applyDefaultSoundToUpcoming(picked)
            message = "Varsayılan alarm sesi değiştirildi."
            return@registerForActivityResult
        }
        // Zil sesi çalma anında ImportStore'dan okunur; yeniden kurmaya gerek yok
        events = store.update(uid) { it.copy(soundUri = picked) }
        message = "Alarm sesi değiştirildi."
    }

    private val contactPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = contactFor
        contactFor = null
        if (pending == null) return@registerForActivityResult
        val number = if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let { readPhone(it) } else null
        if (number == null) {
            message = "Kişi seçilmedi; alarm yine de kuruldu."
            return@registerForActivityResult
        }
        // Her alarm çaldığında bu numaraya SMS gidecek
        val target = Messenger.smsNumber(number)
        pending.second.forEach { e -> events = store.update(e.uid) { it.copy(smsNumber = target) } }
        message = "Her alarm çaldığında $target numarasına SMS gidecek."
    }

    private val smsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchContactPicker()
        } else {
            contactFor = null
            message = "SMS izni verilmedi; SMS kurulmadı."
        }
    }

    private val calendarPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadCalendar() else message = "Takvim izni verilmedi."
    }

    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message = "Bildirim izni verilmedi; alarm ekranı görünmeyebilir."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ImportStore(this)
        defaults = AlarmDefaults(this)
        defaultSound = defaults.soundUri
        defaultVibrate = defaults.vibrate
        events = store.load()
        AppLog.i(this, "uygulama açıldı")

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    AlarmScreen(
                        events = events,
                        message = message,
                        onPick = { pickFile.launch(arrayOf("text/calendar", "*/*")) },
                        onCalendar = ::importFromCalendar,
                        onOpenLink = ::openLink,
                        onOpenSettings = ::openAppSettings,
                        onTest = ::addTestAlarm,
                        onToggle = ::toggle,
                        onReminderChange = ::changeReminder,
                        onPickSound = ::pickSound,
                        onVibrateChange = ::changeVibrate,
                        onDelete = ::deleteEvent,
                        showLogPermission = !logAccess,
                        onLogPermission = ::openFileAccessSettings,
                        showBatteryWarning = !batteryUnrestricted,
                        onBattery = ::openBatterySettings,
                        showAutostart = isXiaomi(),
                        onAutostart = ::openAutostartSettings,
                        defaultSound = defaultSound,
                        defaultVibrate = defaultVibrate,
                        onPickDefaultSound = { pickSound(DEFAULT_TARGET) },
                        onDefaultVibrate = ::changeDefaultVibrate,
                        onClearSms = ::clearSms,
                        onPeriodic = ::openPeriodic,
                        onSmsHistory = ::openSmsHistory
                    )
                    importChoice?.let { list ->
                        ImportChoiceDialog(
                            count = list.size,
                            onKeepForMe = {
                                importChoice = null
                                keepForMe(list)
                            },
                            onChannel = { channel ->
                                importChoice = null
                                chooseChannel(list, channel)
                            },
                            onSmsOnly = {
                                importChoice = null
                                chooseChannel(list, Messenger.Channel.SMS, ringForMe = false)
                            },
                            onDismiss = { importChoice = null }
                        )
                    }
                }
            }
        }
        handleIncoming(intent)
    }

    override fun onResume() {
        super.onResume()
        logAccess = AppLog.hasFileAccess()
        batteryUnrestricted = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
    }

    /** Pil kısıtlamasını kaldırma isteği; alarmın kapalıyken gecikmesini önler. */
    private fun openBatterySettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        } catch (e: ActivityNotFoundException) {
            openAppSettings()
        }
    }

    /** Xiaomi / Redmi / POCO'da otomatik başlatma ekranı; kapalıysa uygulama açılmaz ve alarmlar düşer. */
    private fun openAutostartSettings() {
        try {
            startActivity(
                Intent().setComponent(
                    ComponentName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.autostart.AutoStartManagementActivity"
                    )
                )
            )
        } catch (e: ActivityNotFoundException) {
            openAppSettings()
        }
    }

    private fun isXiaomi(): Boolean =
        Build.MANUFACTURER.lowercase(Locale.ROOT) in setOf("xiaomi", "redmi", "poco")

    /** Tüm dosyalara erişim ayarını açar; log dosyasının yazılabilmesi için gerekli. */
    private fun openFileAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: ActivityNotFoundException) {
            message = "Dosya erişimi ayarı açılamadı."
        }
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

    /**
     * .ics dosyasını okur. Tekrarlı etkinlikler için yalnızca bir sonraki ilgili gün
     * tek alarm olarak kurulur; periyodik alarm oluşturulmaz.
     */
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

        val now = LocalDateTime.now()
        val oneOff = IcsParser.parse(text, now).mapNotNull { e ->
            if (!e.isRepeating) {
                e
            } else {
                Schedule.nextFireTime(e, 0, now)?.let { next ->
                    // Başlangıç ve bitiş de aynı kadar kaydırılır ki kart ve alarm ekranı tutarlı olsun
                    val shift = Duration.between(e.alarmTime, next)
                    e.copy(
                        alarmTime = next,
                        repeatDays = emptySet(),
                        startTime = e.startTime?.plus(shift),
                        endTime = e.endTime?.plus(shift)
                    )
                }
            }
        }
        if (oneOff.isEmpty()) {
            message = "Eklenebilir etkinlik bulunamadı. Tüm gün ve geçmiş etkinlikler atlanır."
            return
        }

        offerImport(oneOff)
    }

    /**
     * Bulunan etkinlikleri kime gönderileceği sorusuyla sunar. Yeni alarmlar varsayılan ses ve
     * titreşimi alır; mevcut alarmların ayarı store.merge içinde korunur. Alarm her durumda kurulur.
     */
    private fun offerImport(list: List<ImportedEvent>) {
        importChoice = list
        message = "${list.size} etkinlik bulundu."
    }

    /** Takvim izni yoksa ister; varsa yaklaşan toplantıları takvimden okur. */
    private fun importFromCalendar() {
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            loadCalendar()
        } else {
            calendarPermission.launch(Manifest.permission.READ_CALENDAR)
        }
    }

    private fun loadCalendar() {
        val found = try {
            CalendarSource.upcoming(this)
        } catch (e: SecurityException) {
            AppLog.e(this, "takvim izni yok: ${e.message}")
            message = "Takvim izni verilmedi."
            return
        }
        if (found.isEmpty()) {
            message = "Önümüzdeki 14 günde alarm kurulabilecek takvim etkinliği yok."
            return
        }
        AppLog.i(this, "takvimden okundu: ${found.size} etkinlik")
        offerImport(found)
    }

    /** Alarmları bu telefonda kurar ve listeyi günceller. */
    private fun keepForMe(list: List<ImportedEvent>) {
        events = store.merge(list.map { it.copy(soundUri = defaultSound, vibrate = defaultVibrate) })
        AlarmScheduler.scheduleAll(this, events)
        AppLog.i(this, "içe aktarıldı: ${list.size} etkinlik")
        message = "${list.size} alarm kuruldu." + logNote()
    }

    /** Bana alarm kurar, sonra seçilen kanal için kişi seçtirir ya da doğrudan paylaşır. */
    private fun chooseChannel(list: List<ImportedEvent>, channel: Messenger.Channel, ringForMe: Boolean = true) {
        keepForMe(list.map { it.copy(ringForMe = ringForMe) })
        contactFor = Pair(channel, list)
        // SMS'in alarm çalarken gönderilebilmesi için izin önce alınır
        if (checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            launchContactPicker()
        } else {
            smsPermission.launch(Manifest.permission.SEND_SMS)
        }
    }

    private fun launchContactPicker() {
        try {
            // Tür belirtilmezse bazı telefonlarda rehber yerine dosya seçici açılır
            contactPicker.launch(
                Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE)
            )
        } catch (e: ActivityNotFoundException) {
            contactFor = null
            message = "Rehber uygulaması açılamadı."
        }
    }

    private fun openPeriodic() {
        startActivity(Intent(this, PeriodicSmsActivity::class.java))
    }

    private fun openSmsHistory() {
        startActivity(Intent(this, SmsHistoryActivity::class.java))
    }

    /** Alarm kaydındaki SMS numarasını siler. */
    private fun clearSms(uid: String) {
        events = store.update(uid) { it.copy(smsNumber = null) }
        message = "SMS kaldırıldı."
    }

    /** Rehberden seçilen kişinin telefon numarasını okur. */
    private fun readPhone(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun toggle(uid: String, on: Boolean) {
        events = store.update(uid) { it.copy(enabled = on) }
        reschedule(uid)
    }

    private fun changeReminder(uid: String, reminder: Reminder) {
        events = store.update(uid) { it.copy(reminder = reminder) }
        reschedule(uid)
    }

    private fun changeDefaultVibrate(on: Boolean) {
        defaults.vibrate = on
        defaultVibrate = on
        applyDefaultVibrateToUpcoming(on)
    }

    /** Henüz çalmamış (gelecekteki) alarmların sesini yeni varsayılana eşitler. Geçmiş alarmlara dokunmaz. */
    private fun applyDefaultSoundToUpcoming(sound: String?) {
        val now = LocalDateTime.now()
        events.filter { it.alarmTime.isAfter(now) }.forEach { e ->
            store.update(e.uid) { it.copy(soundUri = sound) }
        }
        events = store.load()
    }

    /** Henüz çalmamış (gelecekteki) alarmların titreşimini yeni varsayılana eşitler. */
    private fun applyDefaultVibrateToUpcoming(on: Boolean) {
        val now = LocalDateTime.now()
        events.filter { it.alarmTime.isAfter(now) }.forEach { e ->
            store.update(e.uid) { it.copy(vibrate = on) }
        }
        events = store.load()
    }

    private fun changeVibrate(uid: String, on: Boolean) {
        events = store.update(uid) { it.copy(vibrate = on) }
    }

    /** Sistem zil seçicisini açar. Sonuç [ringtonePicker] içinde kaydedilir. */
    private fun pickSound(uid: String) {
        val currentSound = if (uid == DEFAULT_TARGET) defaultSound else events.firstOrNull { it.uid == uid }?.soundUri
        val current = currentSound?.let { Uri.parse(it) }
        soundTargetUid = uid
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm sesi")
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
        try {
            ringtonePicker.launch(intent)
        } catch (e: ActivityNotFoundException) {
            soundTargetUid = null
            message = "Ses seçici açılamadı."
        }
    }

    @Suppress("DEPRECATION")
    private fun pickedRingtone(data: Intent?): Uri? =
        data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)

    private fun deleteEvent(uid: String) {
        AlarmScheduler.cancelEvent(this, uid)
        events = store.delete(uid)
        message = "Alarm silindi."
    }

    private fun reschedule(uid: String) {
        events.firstOrNull { it.uid == uid }?.let { AlarmScheduler.scheduleEvent(this, it) }
    }

    /** Alarm çalıp çalmadığını hızlıca denemek için 1 dakika sonrasına test alarmı kurar. */
    private fun addTestAlarm() {
        val at = LocalDateTime.now().plusMinutes(1).withSecond(0).withNano(0)
        val test = ImportedEvent(
            uid = "test-alarm",
            title = "Test alarmı",
            alarmTime = at,
            repeatDays = emptySet(),
            meetingLink = null,
            ruleNote = null
        )
        store.merge(listOf(test))
        // Test her zaman tek alarm kurar; önceki hatırlatma ayarları sıfırlanır
        events = store.update("test-alarm") { it.copy(enabled = true, reminder = Reminder()) }
        reschedule("test-alarm")
        message = "Test alarmı 1 dakika sonra çalacak." + logNote()
    }

    private fun logNote(): String = AppLog.lastError?.let { "\nLog hatası: $it" }.orEmpty()

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            message = "Bağlantı açılamadı."
        }
    }

    /** Uygulamanın ayar sayfası: .ics varsayılanını ve bildirim/alarm izinlerini buradan değiştirebilirsiniz. */
    private fun openAppSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: ActivityNotFoundException) {
            message = "Ayarlar sayfası açılamadı."
        }
    }
}

@Composable
private fun AlarmScreen(
    events: List<ImportedEvent>,
    message: String?,
    onPick: () -> Unit,
    onCalendar: () -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onTest: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onReminderChange: (String, Reminder) -> Unit,
    onPickSound: (String) -> Unit,
    onVibrateChange: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onClearSms: (String) -> Unit,
    onPeriodic: () -> Unit,
    onSmsHistory: () -> Unit,
    showLogPermission: Boolean,
    onLogPermission: () -> Unit,
    showBatteryWarning: Boolean,
    onBattery: () -> Unit,
    showAutostart: Boolean,
    onAutostart: () -> Unit,
    defaultSound: String?,
    defaultVibrate: Boolean,
    onPickDefaultSound: () -> Unit,
    onDefaultVibrate: (Boolean) -> Unit
) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Alarmlar", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onPick) { Text("ICS dosyası ekle") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onCalendar) { Text("Takvimden ekle") }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onPeriodic) { Text("Periyodik SMS") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onSmsHistory) { Text("SMS geçmişi") }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onTest) { Text("Test (1 dk)") }
            TextButton(onClick = onOpenSettings) { Text("Ayarlar") }
        }
        Spacer(Modifier.height(8.dp))

        DefaultsCard(
            soundUri = defaultSound,
            vibrate = defaultVibrate,
            onPickSound = onPickDefaultSound,
            onVibrate = onDefaultVibrate
        )
        Spacer(Modifier.height(8.dp))

        message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        if (showLogPermission) {
            TextButton(onClick = onLogPermission) { Text("Log için tüm dosyalara erişim izni ver") }
        }

        if (showBatteryWarning) {
            Text(
                "Alarmın telefon kapalıyken de vaktinde çalması için pil kısıtlamasını kaldırın.",
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = onBattery) { Text("Pil kısıtlamasını kaldır") }
        }

        if (showAutostart) {
            TextButton(onClick = onAutostart) { Text("Otomatik başlatmayı aç (Xiaomi)") }
        }

        Spacer(Modifier.height(8.dp))

        if (events.isEmpty()) {
            Spacer(Modifier.height(32.dp))
            Text(
                "Henüz alarm yok.\nBir .ics dosyası ekleyin veya dosyayı bu uygulamayla açın.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        // Liste: güne göre gruplu. Takvim: haftalık şerit ve seçilen günün alarmları
        var calendarMode by remember { mutableStateOf(false) }
        var selectedDay by remember { mutableStateOf(LocalDate.now()) }
        val sorted = events.sortedBy { it.alarmTime }
        val byDay = sorted.groupBy { it.alarmTime.toLocalDate() }

        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !calendarMode, onClick = { calendarMode = false }, label = { Text("Liste") })
            Spacer(Modifier.width(8.dp))
            FilterChip(selected = calendarMode, onClick = { calendarMode = true }, label = { Text("Takvim") })
        }
        Spacer(Modifier.height(8.dp))

        if (calendarMode) {
            WeekStrip(
                selected = selectedDay,
                daysWithAlarms = byDay.keys,
                onSelect = { selectedDay = it },
                onShiftWeek = { selectedDay = selectedDay.plusDays(it) }
            )
            Spacer(Modifier.height(8.dp))
        }
        val visibleDays = if (calendarMode) byDay.filterKeys { it == selectedDay } else byDay

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (calendarMode && visibleDays.isEmpty()) {
                item { Text("Bu günde alarm yok.", style = MaterialTheme.typography.bodyMedium) }
            }
            for ((day, dayEvents) in visibleDays) {
                item(key = "day-$day") { DayHeader(day) }
                items(dayEvents, key = { it.uid }) { event ->
                    EventRow(
                        event = event,
                        onToggle = { on -> onToggle(event.uid, on) },
                        onReminderChange = { r -> onReminderChange(event.uid, r) },
                        onPickSound = { onPickSound(event.uid) },
                        onVibrateChange = { on -> onVibrateChange(event.uid, on) },
                        onDelete = { onDelete(event.uid) },
                        onClearSms = { onClearSms(event.uid) },
                        onOpenLink = onOpenLink
                    )
                }
            }
        }
    }
}

/** Haftalık takvim şeridi: gün seçilir, alarmı olan günlerde nokta görünür. */
@Composable
private fun WeekStrip(
    selected: LocalDate,
    daysWithAlarms: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit,
    onShiftWeek: (Long) -> Unit
) {
    val monday = selected.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onShiftWeek(-7L) }) { Text("‹") }
            Text(
                monday.format(MONTH_FORMAT),
                Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleSmall
            )
            TextButton(onClick = { onShiftWeek(7L) }) { Text("›") }
        }
        Row(Modifier.fillMaxWidth()) {
            for (i in 0L..6L) {
                val day = monday.plusDays(i)
                val isSelected = day == selected
                val fg = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onSelect(day) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        day.dayOfWeek.getDisplayName(TextStyle.SHORT, TR_LOCALE),
                        style = MaterialTheme.typography.labelSmall,
                        color = fg
                    )
                    Text("${day.dayOfMonth}", style = MaterialTheme.typography.bodyLarge, color = fg)
                    val dot = when {
                        day !in daysWithAlarms -> Color.Transparent
                        isSelected -> fg
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Box(Modifier.size(5.dp).clip(CircleShape).background(dot))
                }
            }
        }
    }
}

private val TR_LOCALE: Locale = Locale.forLanguageTag("tr")
private val MONTH_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", TR_LOCALE)

/** İçe aktarmadan sonra: sadece bana mı, yoksa başkasına da mı gönderilsin. */
@Composable
private fun ImportChoiceDialog(
    count: Int,
    onKeepForMe: () -> Unit,
    onChannel: (Messenger.Channel) -> Unit,
    onSmsOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Toplantı kime gönderilsin?") },
        text = {
            Column {
                Text(
                    "$count etkinlik bulundu. Alarm sizin için her durumda kurulur.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onKeepForMe, modifier = Modifier.fillMaxWidth()) { Text("Sadece bana") }
                TextButton(
                    onClick = { onChannel(Messenger.Channel.SMS) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Bana ve başkasına SMS ile (doğrudan gönderilir)") }
                TextButton(onClick = onSmsOnly, modifier = Modifier.fillMaxWidth()) {
                    Text("Sadece başkasına SMS ile (bana alarm çalmaz)")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

/** Yeni alarmlar için varsayılan ses ve titreşim. Mevcut alarmlar kendi ayarlarını korur. */
@Composable
private fun DefaultsCard(
    soundUri: String?,
    vibrate: Boolean,
    onPickSound: () -> Unit,
    onVibrate: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val soundName = remember(soundUri) { soundTitle(context, soundUri) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Yeni alarmlar için varsayılan", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Alarm sesi", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        soundName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onPickSound) { Text("Değiştir") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Titreşim", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = vibrate, onCheckedChange = onVibrate)
            }
        }
    }
}

@Composable
private fun DayHeader(day: LocalDate) {
    val today = LocalDate.now()
    val label = when (day) {
        today -> "Bugün"
        today.plusDays(1) -> "Yarın"
        else -> day.format(DAY_FORMAT)
    }
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
    )
}

/** Normal bir alarm kartı gibi: büyük saat, altında bilgi, sağda aç/kapat. Dokununca ayrıntılar açılır. */
@Composable
private fun EventRow(
    event: ImportedEvent,
    onToggle: (Boolean) -> Unit,
    onReminderChange: (Reminder) -> Unit,
    onPickSound: () -> Unit,
    onVibrateChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onClearSms: () -> Unit,
    onOpenLink: (String) -> Unit
) {
    var expanded by remember(event.uid) { mutableStateOf(false) }
    val context = LocalContext.current
    val soundName = remember(event.soundUri) { soundTitle(context, event.soundUri) }

    Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        event.alarmTime.format(TIME_FORMAT),
                        style = MaterialTheme.typography.displayMedium
                    )
                    Text(
                        event.title,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        summaryLine(event),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = event.enabled, onCheckedChange = onToggle)
            }

            if (expanded) {
                Spacer(Modifier.height(8.dp))
                EventDetails.infoLines(event).forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(2.dp))
                }
                event.smsNumber?.let { number ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Her alarmda SMS: $number" + if (!event.ringForMe) "\nBana alarm çalmaz" else "",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = onClearSms) { Text("Kaldır") }
                    }
                }
                event.description?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                event.ruleNote?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                }

                Stepper(
                    label = "Alarm sayısı",
                    value = event.reminder.count,
                    range = Reminder.COUNT_RANGE,
                    step = 1,
                    onChange = { onReminderChange(event.reminder.copy(count = it)) }
                )
                Stepper(
                    label = "Aralık (dakika)",
                    value = event.reminder.intervalMinutes,
                    range = Reminder.INTERVAL_RANGE,
                    step = 1,
                    onChange = { onReminderChange(event.reminder.copy(intervalMinutes = it)) }
                )

                if (event.reminder.count > 1) {
                    val times = ReminderPlan.alarmTimes(event.alarmTime, event.reminder)
                        .joinToString(", ") { it.format(TIME_FORMAT) }
                    Text("Çalacak saatler: $times", style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Alarm sesi", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            soundName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onPickSound) { Text("Değiştir") }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Titreşim", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = event.vibrate, onCheckedChange = onVibrateChange)
                }

                Row {
                    event.meetingLink?.let { link ->
                        TextButton(onClick = { onOpenLink(link) }) { Text("Toplantı linki") }
                    }
                    TextButton(onClick = onDelete) { Text("Sil") }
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
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value > range.first
        ) { Text("−") }
        Text("$value", style = MaterialTheme.typography.bodyLarge)
        TextButton(
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value < range.last
        ) { Text("+") }
    }
}

/** Örn: "2 alarm · 5 dk arayla" veya "Tek alarm" */
private fun summaryLine(event: ImportedEvent): String {
    val count = event.reminder.count
    return if (count > 1) "$count alarm · ${event.reminder.intervalMinutes} dk arayla" else "Tek alarm"
}

/** Seçilen zil sesinin adını döndürür. Seçim yoksa varsayılan alarm sesi. */
private fun soundTitle(context: Context, uri: String?): String {
    if (uri == null) return "Varsayılan alarm sesi"
    return try {
        RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) ?: "Seçilen ses"
    } catch (e: Exception) {
        "Seçilen ses"
    }
}

private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("tr"))
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
