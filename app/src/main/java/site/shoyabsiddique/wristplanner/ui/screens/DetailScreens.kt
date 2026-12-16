package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.entries
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.ui.ActivityRings
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BarChart
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.stamp
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private const val DAY_MS = 86_400_000L

private enum class Span(val label: String, val days: Int) { Day("D", 1), Week("W", 7), Month("M", 30) }

private class MetricInfo(val title: String, val unit: String, val color: Color, val about: String)

private fun info(metric: Metric) = when (metric) {
    Metric.Steps -> MetricInfo("Step Count", "", Fit.Lavender, "Steps are the running total the watch reports. Each day starts again from zero.")
    Metric.HeartRate -> MetricInfo("Heart Rate", "bpm", Fit.Red, "Readings you measured plus the ones the watch takes by itself through the day.")
    Metric.SpO2 -> MetricInfo("Blood Oxygen", "%", Fit.Blue, "Measured by the watch. Readings usually sit between 95 and 100 percent at rest.")
    Metric.Hrv -> MetricInfo("Variability", "ms", Fit.Green, "Heart rate variability measured with the phone camera. Compare readings taken at the same time of day.")
}

/** One bar per slot: hours for a day, calendar days otherwise. Steps use the day's highest total, others the average. */
private fun buckets(metric: Metric, samples: List<Sample>, span: Span, start: Long): List<Float> {
    if (span == Span.Day) {
        if (metric == Metric.Steps) {
            val bars = FloatArray(24)
            samples.zipWithNext().forEach { (a, b) -> bars[localTime(b.at).hour] += (b.value - a.value).coerceAtLeast(0).toFloat() }
            return bars.toList()
        }
        val byHour = samples.groupBy { localTime(it.at).hour }
        return (0 until 24).map { h -> byHour[h]?.map { it.value }?.average()?.toFloat() ?: 0f }
    }
    val byDay = samples.groupBy { ((it.at - start) / DAY_MS).toInt() }
    return (0 until span.days).map { d ->
        val list = byDay[d]?.map { it.value }.orEmpty()
        when {
            list.isEmpty() -> 0f
            metric == Metric.Steps -> list.max().toFloat()
            else -> list.average().toFloat()
        }
    }
}

@Composable
private fun DetailFrame(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
private fun Stat(label: String, value: String, unit: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        BigNumber(value, unit, color, size = 26)
    }
}

@Composable
fun MetricDetailScreen(metricName: String, onBack: () -> Unit) {
    val metric = Metric.valueOf(metricName)
    val about = info(metric)
    val revision by Store.revision.collectAsState()
    var span by rememberSaveable { mutableStateOf(Span.Day) }
    val today = LocalDate.now().atStartOfDay().millis()
    val start = today - (span.days - 1) * DAY_MS
    val samples = remember(revision, span) { Store.samples(metric, start) }
    val bars = remember(samples, span) { buckets(metric, samples, span, start) }
    val steps = metric == Metric.Steps
    val shown = bars.filter { it > 0f }
    val latest = remember(revision) { Store.latest(metric) }

    DetailFrame(onBack) {
        Text(about.title, style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Fit.Card).padding(4.dp)) {
            Span.entries.forEach { option ->
                val chosen = option == span
                Text(
                    option.label,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(if (chosen) Fit.Raised else Color.Transparent)
                        .clickable { span = option }.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (chosen) Color.White else Fit.Label,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        AppCard(padding = 18) {
            val headline = when {
                steps -> if (span == Span.Day) samples.lastOrNull()?.value?.takeIf { samples.last().at >= today } ?: 0 else shown.takeIf { it.isNotEmpty() }?.average()?.toInt() ?: 0
                shown.isEmpty() -> null
                else -> samples.map { it.value }.average().toInt()
            }
            Text(
                when {
                    steps && span == Span.Day -> "TOTAL TODAY"
                    steps -> "DAILY AVERAGE"
                    else -> "AVERAGE"
                },
                style = MaterialTheme.typography.labelMedium, color = Fit.Label,
            )
            BigNumber(headline?.let { "%,d".format(it) } ?: "–", about.unit, about.color, size = 44)
            Text(
                when (span) {
                    Span.Day -> LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
                    else -> "Last ${span.days} days"
                },
                style = MaterialTheme.typography.labelMedium, color = Fit.Label,
            )
            Spacer(Modifier.height(12.dp))
            if (bars.none { it > 0f }) {
                Text("No readings in this period yet.", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
            } else {
                val name = { i: Int ->
                    if (span == Span.Day) "%02d:00".format(i)
                    else localTime(start + i * DAY_MS).format(DateTimeFormatter.ofPattern("EEE, d MMM"))
                }
                BarChart(
                    bars, about.color,
                    read = { i ->
                        val value = bars[i]
                        val amount = if (value <= 0f) "No reading" else "%,d %s".format(value.roundToInt(), about.unit).trim()
                        val time = if (span == Span.Day) "%02d:00–%02d:00".format(i, (i + 1) % 24) else name(i)
                        "$amount · $time"
                    },
                    edge = name, key = span, height = 56.dp, share = 0.42f, corner = null, empty = Color(0xFF3A3A3C),
                    labels = when (span) {
                        Span.Day -> listOf("12A", "6A", "12P", "6P")
                        Span.Week -> (0 until 7 step 2).map { localTime(start + it * DAY_MS).dayOfWeek.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }
                        Span.Month -> listOf(0, 10, 20, 29).map { localTime(start + it * DAY_MS).let { t -> "${t.monthValue}/${t.dayOfMonth}" } }
                    },
                )
            }
        }
        if (samples.isNotEmpty()) {
            AppCard(padding = 18) {
                Text("Highlights", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (steps) {
                        Stat("Best", "%,d".format(shown.maxOrNull()?.toInt() ?: 0), "", about.color)
                        Stat("Lowest", "%,d".format(shown.minOrNull()?.toInt() ?: 0), "", about.color)
                        Stat("Readings", samples.size.toString(), "", about.color)
                    } else {
                        Stat("Highest", samples.maxOf { it.value }.toString(), about.unit, about.color)
                        Stat("Lowest", samples.minOf { it.value }.toString(), about.unit, about.color)
                        Stat("Readings", samples.size.toString(), "", about.color)
                    }
                }
            }
        }
        latest?.let {
            AppCard(padding = 18) {
                Text("Latest", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                BigNumber("%,d".format(it.value), about.unit, about.color, size = 30)
                Text(stamp(it.at), style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            }
        }
        if (samples.size > 1) {
            AppCard(padding = 18) {
                Text("Recent", style = MaterialTheme.typography.titleMedium)
                samples.takeLast(8).reversed().forEach {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stamp(it.at), style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                        Text("%,d %s".format(it.value, about.unit).trim(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        AppCard(padding = 18) {
            Text("About", style = MaterialTheme.typography.titleMedium)
            Text(about.about, style = MaterialTheme.typography.bodyMedium, color = Fit.Label, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** What tapping the rings opens: pick a recent day, see its rings and what made them up. */
@Composable
fun ActivityDetailScreen(onBack: () -> Unit, onOpenWorkout: (Long) -> Unit, onGoals: () -> Unit = {}) {
    val revision by Store.revision.collectAsState()
    var offset by rememberSaveable { mutableStateOf(0) }
    val today = LocalDate.now()
    val day = today.minusDays(offset.toLong())
    val dayStart = day.atStartOfDay().millis()
    val dayEnd = day.plusDays(1).atStartOfDay().millis()
    val steps = remember(revision, day) { Store.samples(Metric.Steps, dayStart).filter { it.at < dayEnd }.maxOfOrNull { it.value } ?: 0 }
    val hours = remember(revision, day) { Store.samples(Metric.HeartRate, dayStart).filter { it.at < dayEnd }.map { localTime(it.at).hour }.toSet().size }
    val done = remember(revision, day) { Store.marks(dayStart).count { it.status == "done" && it.at in dayStart until dayEnd } }
    val left = remember(revision, day) { if (offset == 0) entries(dayStart, dayEnd).size else 0 }
    val planned = done + left
    val workouts = remember(revision, day) { Store.workouts().filter { it.startedAt in dayStart until dayEnd } }

    DetailFrame(onBack) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Activity", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
            Text(
                "Goals",
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Fit.Card).clickable(onClick = onGoals).padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelLarge, color = Fit.Lime,
            )
        }
        Row(Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (13 downTo 0).forEach { back ->
                val date = today.minusDays(back.toLong())
                val chosen = back == offset
                Column(
                    Modifier.clip(RoundedCornerShape(24.dp)).background(if (chosen) Fit.Lime else Fit.Card)
                        .clickable { offset = back }.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(date.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelMedium, color = if (chosen) Color.Black else Fit.Label)
                    Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium, color = if (chosen) Color.Black else Color.White)
                }
            }
        }
        AppCard(padding = 18) {
            Text(day.format(DateTimeFormatter.ofPattern("EEEE, MMM d")), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                ActivityRings(
                    outer = steps / Store.stepGoal.toFloat(),
                    middle = if (planned == 0) 0f else done / planned.toFloat(),
                    inner = hours / Store.readingGoal.toFloat(),
                    size = 140.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Steps", "%,d".format(steps), "/%,d".format(Store.stepGoal), Fit.Red)
                    Stat("Reminders", done.toString(), "/$planned done", Fit.Green)
                    Stat("Readings", hours.toString(), "/${Store.readingGoal} hrs", Fit.Blue)
                }
            }
        }
        AppCard(padding = 18) {
            Text("Workouts", style = MaterialTheme.typography.titleMedium)
            if (workouts.isEmpty()) Text("No workouts on this day.", style = MaterialTheme.typography.bodyMedium, color = Fit.Label, modifier = Modifier.padding(top = 4.dp))
        }
        workouts.forEach { WorkoutCard(it, onClick = { onOpenWorkout(it.startedAt) }) }
    }
}
