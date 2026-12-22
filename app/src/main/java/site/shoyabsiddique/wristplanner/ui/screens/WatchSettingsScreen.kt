package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhonelinkRing
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.IconBubble
import site.shoyabsiddique.wristplanner.ui.SectionTitle
import site.shoyabsiddique.wristplanner.ui.SwitchRow
import site.shoyabsiddique.wristplanner.ui.WatchStatus
import site.shoyabsiddique.wristplanner.watch.Watch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchSettingsScreen(watch: WatchStatus, onBack: () -> Unit, onShowSetup: () -> Unit) {
    val revision by Store.revision.collectAsState()
    val time = remember(revision) { Store.restoreTime }
    val alarms = remember(revision) { Store.restoreAlarms }
    val phoneToo = remember(revision) { Store.phoneToo }
    val colors = MaterialTheme.colorScheme
    var assistant by rememberSaveable { mutableStateOf(false) }
    if (assistant) {
        AssistantScreen { assistant = false }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Watch Settings") },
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBubble(Icons.Rounded.Watch)
                    Column {
                        Text(watch.name, style = MaterialTheme.typography.titleLarge)
                        val state = if (watch.connected) "Connected" else "Disconnected"
                        val battery = watch.battery?.let { " · $it%" } ?: ""
                        Text(
                            "$state$battery · ${watch.synced}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { Watch.find() }, enabled = watch.connected, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" Find my watch", maxLines = 1)
                    }
                    Button(onClick = { Watch.syncNow() }, enabled = watch.connected, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" Sync now", maxLines = 1)
                    }
                }
                TextButton(onClick = onShowSetup) { Text("Change watch or permissions") }
            }

            AppCard(Modifier.clickable { assistant = true }, shape = MaterialTheme.shapes.large) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBubble(Icons.Rounded.Mic)
                    Column(Modifier.weight(1f)) {
                        Text("Watch assistant", style = MaterialTheme.typography.titleMedium)
                        Text("Ask by voice from your wrist", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
                }
            }

            AppCard(shape = MaterialTheme.shapes.large) {
                SwitchRow(
                    "Also notify on this phone",
                    phoneToo,
                    { Store.phoneToo = it },
                    detail = "When off, the phone only shows a reminder the watch could not take",
                )
            }

            SectionTitle("Restore on reconnect", Modifier.padding(top = 8.dp))
            Text("Put these back after your watch powers off.", color = colors.onSurfaceVariant)
            AppCard(shape = MaterialTheme.shapes.large) {
                SwitchRow("Time", time, { Store.restoreTime = it })
                SwitchRow(
                    "Next alarm",
                    alarms,
                    { Store.restoreAlarms = it; Watch.refreshAlarm() },
                    detail = "Uses the watch's third alarm slot",
                )
            }

            SectionTitle("Remote buttons", Modifier.padding(top = 8.dp))
            Text("What the watch controls do on your phone.", color = colors.onSurfaceVariant)
            AppCard(shape = MaterialTheme.shapes.large) {
                RemoteRow(Icons.Rounded.SkipPrevious, "Previous", "Previous track")
                RemoteRow(Icons.Rounded.SkipNext, "Next", "Next track")
                RemoteRow(Icons.Rounded.PlayArrow, "Play/Pause", "Toggle media")
                RemoteRow(Icons.Rounded.PhonelinkRing, "Find phone", "Ring at max volume")
            }
        }
    }
}

@Composable
private fun RemoteRow(icon: ImageVector, button: String, action: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(button, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(action, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
