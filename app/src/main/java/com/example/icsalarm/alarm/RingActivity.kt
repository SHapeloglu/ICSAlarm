package com.example.icsalarm.alarm

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.icsalarm.data.ImportStore
import com.example.icsalarm.model.EventDetails
import com.example.icsalarm.model.ImportedEvent
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Alarm çaldığında kilit ekranının üzerinde açılan tam ekran ekran. Toplantı bilgilerini kayıttan okur. */
class RingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        val uid = intent.getStringExtra(RingService.EXTRA_UID)
        val fallbackTitle = intent.getStringExtra(RingService.EXTRA_TITLE) ?: "Alarm"
        val fallbackLink = intent.getStringExtra(RingService.EXTRA_LINK)
        // Kayıt silinmiş olsa bile en azından başlık ve bağlantı gösterilir
        val event = uid?.let { ImportStore(this).get(it) }

        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    RingContent(
                        event = event,
                        fallbackTitle = fallbackTitle,
                        link = event?.meetingLink ?: fallbackLink,
                        onOpenLink = ::openLink,
                        onSnooze = {
                            sendToService(RingService.ACTION_SNOOZE, uid)
                            finish()
                        },
                        onStop = {
                            sendToService(RingService.ACTION_STOP, uid)
                            finish()
                        }
                    )
                }
            }
        }
    }

    private fun sendToService(action: String, uid: String?) {
        startService(
            Intent(this, RingService::class.java)
                .setAction(action)
                .putExtra(RingService.EXTRA_UID, uid)
        )
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            // Bağlantıyı açacak uygulama yok
        }
    }

}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun RingContent(
    event: ImportedEvent?,
    fallbackTitle: String,
    link: String?,
    onOpenLink: (String) -> Unit,
    onSnooze: () -> Unit,
    onStop: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(16.dp))
        Text(
            LocalTime.now().format(TIME_FORMAT),
            style = MaterialTheme.typography.displayLarge
        )
        Spacer(Modifier.height(12.dp))
        Text(event?.title ?: fallbackTitle, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)

        if (event != null) {
            Spacer(Modifier.height(16.dp))
            EventDetails.infoLines(event).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(4.dp))
            }
            event.description?.let { desc ->
                Spacer(Modifier.height(12.dp))
                Text(desc, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }

        Spacer(Modifier.height(28.dp))

        if (link != null) {
            Button(onClick = { onOpenLink(link) }, modifier = Modifier.fillMaxWidth()) {
                Text("Toplantıya katıl")
            }
            Spacer(Modifier.height(12.dp))
        }

        OutlinedButton(onClick = onSnooze, modifier = Modifier.fillMaxWidth()) {
            Text("10 dk ertele")
        }

        Spacer(Modifier.height(12.dp))

        Button(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
            Text("Kapat")
        }
    }
}
