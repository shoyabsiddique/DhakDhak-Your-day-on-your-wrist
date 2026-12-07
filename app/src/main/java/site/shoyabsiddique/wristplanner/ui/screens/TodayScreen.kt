package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.IconBubble
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.Entry
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.reminders.entries
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.ui.icon
import site.shoyabsiddique.wristplanner.ui.rememberNow
import site.shoyabsiddique.wristplanner.ui.stamp
import site.shoyabsiddique.wristplanner.ui.SectionTitle
import site.shoyabsiddique.wristplanner.ui.WatchStatus

@Composable
fun TodayScreen(watch: WatchStatus) {
    val context = LocalContext.current
    val revision by Store.revision.collectAsState()
    val now = rememberNow()
    val today = localTime(now).toLocalDate()
    val dayStart = today.atStartOfDay().millis()
    val dayEnd = today.plusDays(1).atStartOfDay().millis()
    val timeline = remember(revision, dayStart) { entries(dayStart, dayEnd) }
    // Looks a week ahead so there is something to show late in the evening.
    val next = remember(revision, now) { entries(now, now + 7 * 86_400_000L).firstOrNull() }
    val steps = remember(revision, dayStart) { Store.latest(Metric.Steps)?.takeIf { it.at >= dayStart } }
    val heart = remember(revision) { Store.latest(Metric.HeartRate) }
    val oxygen = remember(revision) { Store.latest(Metric.SpO2) }
    val colors = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!watch.connected) {
            item {
                Notice(Icons.Rounded.BluetoothDisabled, "Watch not connected. Reminders still show on your phone.")
            }
        }
        if (watch.low) {
            item {
                AppCard(color = colors.errorContainer) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = colors.onErrorContainer)
                        Column {
                            Text("Low watch battery (${watch.battery}%)", style = MaterialTheme.typography.titleMedium, color = colors.onErrorContainer)
                            Text(
                                "Charge soon. Time and alarms are restored when it reconnects.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }
        item {
            AppCard(color = colors.surfaceContainerHigh, padding = 20) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("NEXT UP", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    if (next != null) Text(stamp(next.shownAt), style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(8.dp))
                if (next == null) {
                    Text("Nothing planned", style = MaterialTheme.typography.headlineLarge)
                } else {
                    Text(next.reminder.title, style = MaterialTheme.typography.headlineLarge)
                    Text(away(next.shownAt - now), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Steps", steps?.let { "%,d".format(it.value) } ?: "–", steps, Icons.AutoMirrored.Rounded.DirectionsWalk, Modifier.weight(1f))
                MetricTile("Heart rate", heart?.let { "${it.value} bpm" } ?: "–", heart, Icons.Rounded.Favorite, Modifier.weight(1f))
                MetricTile("SpO2", oxygen?.let { "${it.value}%" } ?: "–", oxygen, Icons.Rounded.WaterDrop, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Today's timeline")
                Text("${timeline.size} items", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
        items(timeline, key = { "${it.reminder.id}-${it.at}" }) { entry ->
            TimelineCard(
                entry,
                onDone = { Scheduler.done(context, entry) },
                onSnooze = { Scheduler.snooze(context, entry) },
                onSkip = { Scheduler.skip(context, entry) },
                modifier = Modifier.animateItem(),
            )
        }
        if (timeline.isEmpty()) {
            item { Text("Nothing left for today.", color = colors.onSurfaceVariant) }
        }
    }
}

private fun away(millis: Long): String {
    val minutes = (millis + 59_999) / 60_000
    return when {
        minutes <= 0 -> "Now"
        minutes < 60 -> "In $minutes min"
        minutes < 24 * 60 -> "In ${minutes / 60} h ${minutes % 60} min"
        else -> "In ${minutes / (24 * 60)} days"
    }
}

@Composable
private fun Notice(icon: ImageVector, text: String) {
    AppCard(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, sample: Sample?, icon: ImageVector, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    AppCard(modifier = modifier, shape = MaterialTheme.shapes.large, padding = 12) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(value, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
        Text(sample?.let { stamp(it.at) } ?: "No data", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun TimelineCard(entry: Entry, onDone: () -> Unit, onSnooze: () -> Unit, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val reminder = entry.reminder
    AppCard(modifier = modifier, shape = MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stamp(entry.shownAt), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    val kind = if (reminder.urgent) "Urgent ${reminder.kind.label.lowercase()}" else reminder.kind.label
                    Text(
                        if (entry.shownAt != entry.at) "$kind · snoozed" else kind,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (reminder.urgent) colors.error else colors.onSurfaceVariant,
                    )
                }
                Text(reminder.title, style = MaterialTheme.typography.titleLarge)
            }
            IconBubble(reminder.icon(), reminder.urgent)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onDone) { Text("Done") }
            FilledTonalButton(onClick = onSnooze) { Text("Snooze") }
            TextButton(onClick = onSkip) { Text("Skip") }
        }
    }
}
