package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.Entry
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.reminders.entries
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.ui.ActivityRings
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.IconBubble
import site.shoyabsiddique.wristplanner.ui.MiniBars
import site.shoyabsiddique.wristplanner.ui.SectionTitle
import site.shoyabsiddique.wristplanner.ui.StatusStrip
import site.shoyabsiddique.wristplanner.ui.WatchStatus
import site.shoyabsiddique.wristplanner.ui.icon
import site.shoyabsiddique.wristplanner.ui.rememberNow
import site.shoyabsiddique.wristplanner.ui.stamp
import site.shoyabsiddique.wristplanner.ui.theme.Fit

/** Daily goals. They become editable with the activity detail screen. */

@Composable
fun TodayScreen(
    watch: WatchStatus,
    onSettings: () -> Unit,
    onActivity: () -> Unit = {},
    onMetric: (Metric) -> Unit = {},
    onSchedule: () -> Unit = {},
    onSleep: () -> Unit = {},
    onScore: (ScorePage) -> Unit = {},
) {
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
    val heartToday = remember(revision, dayStart) { Store.samples(Metric.HeartRate, dayStart) }
    val oxygen = remember(revision) { Store.latest(Metric.SpO2) }
    val variability = remember(revision) { Store.latest(Metric.Hrv) }
    val stepSamples = remember(revision, dayStart) { Store.samples(Metric.Steps, dayStart) }
    val done = remember(revision, dayStart) {
        Store.marks(dayStart).count { it.status == "done" && it.at >= dayStart && it.at < dayEnd }
    }
    val scores = rememberScores()
    val colors = MaterialTheme.colorScheme

    val stepCount = steps?.value ?: 0
    val readingHours = heartToday.map { localTime(it.at).hour }.toSet().size
    val planned = done + timeline.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 150.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!watch.connected) {
            item { Notice(Icons.Rounded.BluetoothDisabled, "Watch not connected. Reminders still show on your phone.") }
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
            AppCard(modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).clickable { onActivity() }, padding = 18) {
                Text("Activity Rings", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    ActivityRings(
                        outer = stepCount / Store.stepGoal.toFloat(),
                        middle = if (planned == 0) 0f else done / planned.toFloat(),
                        inner = readingHours / Store.readingGoal.toFloat(),
                        size = 150.dp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RingLine("Steps", "%,d".format(stepCount), "/%,d".format(Store.stepGoal), Fit.Red)
                        RingLine("Reminders", "$done", "/$planned done", Fit.Green)
                        RingLine("Readings", "$readingHours", "/${Store.readingGoal} hrs", Fit.Blue)
                    }
                }
            }
        }
        item { RecoveryCard(scores) { onScore(ScorePage.Recovery) } }
        item { StrainStressCards(scores, onStrain = { onScore(ScorePage.Strain) }, onStress = { onScore(ScorePage.Stress) }) }
        item { EnergyCard(scores) { onScore(ScorePage.Energy) } }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartCard(
                    "Step Count", steps?.let { "%,d".format(it.value) } ?: "–", "", Fit.Lavender,
                    hourlyIncrease(stepSamples), Modifier.weight(1f).clip(MaterialTheme.shapes.extraLarge).clickable { onMetric(Metric.Steps) },
                )
                ChartCard(
                    "Heart Rate", heartToday.lastOrNull()?.let { "${it.value}" } ?: "–", "bpm", Fit.Red,
                    hourlyAverage(heartToday), Modifier.weight(1f).clip(MaterialTheme.shapes.extraLarge).clickable { onMetric(Metric.HeartRate) },
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ReadingCard("Blood Oxygen", oxygen?.let { "${it.value}" } ?: "–", "%", Fit.Blue, oxygen, Modifier.weight(1f).clip(MaterialTheme.shapes.extraLarge).clickable { onMetric(Metric.SpO2) })
                ReadingCard("Variability", variability?.let { "${it.value}" } ?: "–", "ms", Fit.Green, variability, Modifier.weight(1f).clip(MaterialTheme.shapes.extraLarge).clickable { onMetric(Metric.Hrv) })
            }
        }
        item { SleepCard(revision, onSleep) }
        item {
            AppCard(modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).clickable { onSchedule() }, color = colors.primaryContainer, padding = 18) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("NEXT UP", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    if (next != null) Text(stamp(next.shownAt), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
                Spacer(Modifier.height(8.dp))
                if (next == null) {
                    Text("Nothing planned", style = MaterialTheme.typography.headlineLarge)
                } else {
                    Text(next.reminder.title, style = MaterialTheme.typography.headlineLarge)
                    Text(away(next.shownAt - now), style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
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
        item { StatusStrip(watch, onClick = onSettings) }
    }
}

/** One line beside the rings: a small name, then the value in the ring's colour. */
@Composable
private fun RingLine(name: String, value: String, goal: String, color: Color) {
    Column {
        Text(name, style = MaterialTheme.typography.labelLarge)
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.Bottom) {
            BigNumber(value, "", color, size = 24)
            Text(
                goal.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                color = color,
                modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
            )
        }
    }
}

/** Steps added in each hour of today, worked out from the running total the watch reports. */
private fun hourlyIncrease(samples: List<Sample>): List<Float> {
    val bars = FloatArray(24)
    samples.zipWithNext().forEach { (before, after) ->
        bars[localTime(after.at).hour] += (after.value - before.value).coerceAtLeast(0).toFloat()
    }
    return bars.toList()
}

private fun hourlyAverage(samples: List<Sample>): List<Float> {
    val byHour = samples.groupBy { localTime(it.at).hour }
    return (0 until 24).map { hour -> byHour[hour]?.map { it.value }?.average()?.toFloat() ?: 0f }
}

@Composable
private fun ChartCard(title: String, value: String, unit: String, color: Color, bars: List<Float>, modifier: Modifier) {
    AppCard(modifier = modifier, padding = 14) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text("Today", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Spacer(Modifier.height(4.dp))
        BigNumber(value, unit, color)
        Spacer(Modifier.height(8.dp))
        MiniBars(bars, color, labels = listOf("12A", "6A", "12P", "6P"))
    }
}

@Composable
private fun ReadingCard(title: String, value: String, unit: String, color: Color, sample: Sample?, modifier: Modifier) {
    AppCard(modifier = modifier, padding = 14) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(sample?.let { stamp(it.at) } ?: "No data", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Spacer(Modifier.height(8.dp))
        BigNumber(value, unit, color)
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
    AppCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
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
            Button(onClick = onDone, colors = ButtonDefaults.buttonColors()) { Text("Done") }
            FilledTonalButton(onClick = onSnooze) { Text("Snooze") }
            TextButton(onClick = onSkip) { Text("Skip") }
        }
    }
}
