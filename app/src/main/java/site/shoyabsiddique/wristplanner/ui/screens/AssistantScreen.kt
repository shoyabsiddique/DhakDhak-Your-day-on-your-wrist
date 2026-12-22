package site.shoyabsiddique.wristplanner.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.assistant.Assistant
import site.shoyabsiddique.wristplanner.assistant.AssistantActivity
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.IconBubble
import site.shoyabsiddique.wristplanner.ui.SectionTitle
import site.shoyabsiddique.wristplanner.ui.SwitchRow
import site.shoyabsiddique.wristplanner.ui.theme.Fit

private val ASKS = listOf(
    Triple(Icons.Rounded.Event, "Meetings", "\"What's my next meeting?\""),
    Triple(Icons.Rounded.Bedtime, "Sleep", "\"How did I sleep?\""),
    Triple(Icons.Rounded.Favorite, "Heart rate", "\"What's my heart rate?\""),
    Triple(Icons.AutoMirrored.Rounded.DirectionsWalk, "Steps", "\"How many steps today?\""),
    Triple(Icons.Rounded.Alarm, "Reminders", "\"Remind me to drink water at 5\""),
    Triple(Icons.Rounded.Bolt, "Your custom rules", "Say a rule's name, like \"Room lights\""),
)

/** Setting up the voice assistant and what it has answered. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val revision by Assistant.revision.collectAsState()
    val on = remember(revision) { Assistant.isOn(context) }
    val onWatch = remember(revision) { Assistant.showsOnWatch(context) }
    val forward = remember(revision) { Assistant.forwards(context) }
    val recent = remember(revision) { Assistant.recent(context) }
    var mic by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { mic = it }

    var ai by rememberSaveable { mutableStateOf(false) }
    if (ai) {
        AiScreen { ai = false }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Watch assistant") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppCard {
                SwitchRow(
                    title = "Answer the assistant button", checked = on,
                    onChange = {
                        Assistant.setOn(context, it)
                        if (it && !mic) askMic.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    icon = Icons.Rounded.Mic,
                    detail = "Press it, wait for the beep, then ask",
                )
            }

            AppCard(Modifier.clickable { ai = true }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBubble(Icons.Rounded.AutoAwesome)
                    Column(Modifier.weight(1f)) {
                        Text("AI answers", style = MaterialTheme.typography.titleMedium)
                        Text("For questions it cannot answer itself", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Fit.Label)
                }
            }

            SectionTitle("Set up", Modifier.padding(top = 8.dp))
            AppCard(shape = MaterialTheme.shapes.large) {
                SetUpRow("1", "Allow the microphone", if (mic) "Allowed. Used only after you press the button" else "Used only after you press the button")
                if (!mic) TextButton(onClick = { askMic.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow") }
                SetUpRow("2", "Turn on call audio for the watch", "In the phone's Bluetooth settings")
                SetUpRow("3", "Choose DhakDhak for the button", "Press it once, pick DhakDhak, then Always")
            }

            SectionTitle("You can ask", Modifier.padding(top = 8.dp))
            AppCard(shape = MaterialTheme.shapes.large) {
                ASKS.forEach { (icon, title, example) -> AskRow(icon, title, example) }
            }

            SectionTitle("Answers", Modifier.padding(top = 8.dp))
            AppCard(shape = MaterialTheme.shapes.large) {
                SwitchRow(
                    title = "Show the answer on the watch too", checked = onWatch, onChange = { Assistant.set(context, "onWatch", it) },
                    detail = "As a message, after it is spoken",
                )
                SwitchRow(
                    title = "Other buttons go to Google", checked = forward, onChange = { Assistant.set(context, "forward", it) },
                    detail = "Earbuds and car buttons keep working",
                )
            }

            Button(
                onClick = { context.startActivity(AssistantActivity.tryIntent(context)) },
                enabled = on && mic,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Try it now") }

            SectionTitle("Recent", Modifier.padding(top = 8.dp))
            AppCard(shape = MaterialTheme.shapes.large) {
                if (recent.isEmpty()) Text("What you ask and hear back will be listed here.", color = Fit.Label)
                recent.forEach {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text("\"${it.asked}\"", style = MaterialTheme.typography.titleMedium)
                        Text(it.answered, style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                    }
                }
            }

            Text(
                "Speech is turned into text by your phone's speech service, on the phone when it can. Sound is not kept.",
                style = MaterialTheme.typography.labelMedium,
                color = Fit.Label,
            )
        }
    }
}

@Composable
private fun SetUpRow(number: String, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(number, style = MaterialTheme.typography.titleLarge, color = Fit.Lime)
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
        }
    }
}

@Composable
private fun AskRow(icon: ImageVector, title: String, example: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBubble(icon)
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(example, style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
        }
    }
}
