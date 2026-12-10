package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.Night
import site.shoyabsiddique.wristplanner.health.Stage
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val clock = DateTimeFormatter.ofPattern("HH:mm")
private val dayName = DateTimeFormatter.ofPattern("EEE, MMM d")

private fun stageColor(stage: Stage) = when (stage) {
    Stage.Awake -> Color(0xFFFF6B5A)
    Stage.Rem -> Color(0xFF64D2FF)
    Stage.Light -> Color(0xFF0A84FF)
    Stage.Deep -> Color(0xFF5E5CE6)
}

/** Lanes from lightest to deepest, as sleep charts are usually read. */
private val lanes = listOf(Stage.Awake, Stage.Rem, Stage.Light, Stage.Deep)

fun duration(minutes: Int) = "${minutes / 60}h ${minutes % 60}m"

private fun at(time: LocalDateTime) = time.format(clock)

private fun title(date: LocalDate) = if (date == LocalDate.now()) "Last night" else date.format(dayName)

/** The summary tile shared by the Summary and Health tabs. */
@Composable
fun SleepCard(revision: Int, onOpen: () -> Unit) {
    val night = remember(revision) { Store.nights().firstOrNull() }
    AppCard(modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onOpen), padding = 18) {
        Text("Sleep", style = MaterialTheme.typography.titleMedium)
        Text(night?.let { title(it.date) } ?: "Wear the watch overnight, then sync", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        if (night != null) {
            Spacer(Modifier.height(6.dp))
            BigNumber(duration(night.asleep), "", Color(0xFF64D2FF))
            Spacer(Modifier.height(10.dp))
            Timeline(night, Modifier.fillMaxWidth().height(14.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(at(night.bedtime), style = MaterialTheme.typography.labelSmall, color = Fit.Label)
                Text(at(night.wake), style = MaterialTheme.typography.labelSmall, color = Fit.Label)
            }
        }
    }
}

/** One strip, coloured by stage along the night. */
@Composable
private fun Timeline(night: Night, modifier: Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(7.dp))) {
        val total = night.segments.sumOf { it.minutes }.coerceAtLeast(1)
        var x = 0f
        night.segments.forEach { segment ->
            val width = size.width * segment.minutes / total
            drawRect(stageColor(segment.stage), Offset(x, 0f), Size(width, size.height))
            x += width
        }
    }
}

@Composable
private fun Hypnogram(night: Night) {
    Row(Modifier.fillMaxWidth().height(160.dp)) {
        Column(Modifier.width(52.dp).fillMaxHeight()) {
            lanes.forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    Text(it.label, style = MaterialTheme.typography.labelSmall, color = stageColor(it))
                }
            }
        }
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            val total = night.segments.sumOf { it.minutes }.coerceAtLeast(1)
            val lane = size.height / lanes.size
            var x = 0f
            night.segments.forEach { segment ->
                val width = size.width * segment.minutes / total
                val y = lanes.indexOf(segment.stage) * lane + lane * 0.2f
                drawRoundRect(stageColor(segment.stage), Offset(x, y), Size(width, lane * 0.6f), CornerRadius(4.dp.toPx()))
                x += width
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 52.dp, top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(at(night.bedtime), style = MaterialTheme.typography.labelSmall, color = Fit.Label)
        Text(at(night.wake), style = MaterialTheme.typography.labelSmall, color = Fit.Label)
    }
}

@Composable
fun SleepScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsState()
    val nights = remember(revision) { Store.nights() }
    val goal = remember(revision) { Store.sleepGoal }
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    val night = nights.firstOrNull { it.date.toEpochDay() == chosen } ?: nights.firstOrNull()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sleep", style = MaterialTheme.typography.displayLarge, color = Color.White)
            if (night == null) {
                AppCard(padding = 18) { Text("No sleep recorded yet. Wear the watch overnight, then sync.", color = Fit.Label) }
                return@Column
            }
            AppCard(padding = 18) {
                Text(title(night.date), style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                BigNumber(duration(night.asleep), "", Color(0xFF64D2FF), size = 40)
                Text(
                    "${at(night.bedtime)} to ${at(night.wake)} · ${night.asleep * 100 / (goal * 60)}% of your $goal h goal",
                    style = MaterialTheme.typography.labelMedium, color = Fit.Label,
                )
                Spacer(Modifier.height(14.dp))
                Hypnogram(night)
            }
            AppCard(padding = 18) {
                Text("Stages", style = MaterialTheme.typography.titleMedium)
                val whole = night.segments.sumOf { it.minutes }.coerceAtLeast(1)
                lanes.forEach { stage ->
                    val minutes = night.minutes(stage)
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(stageColor(stage), CircleShape))
                        Text(stage.label, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
                        Text("${duration(minutes)}  ${Math.round(minutes * 100f / whole)}%", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                    }
                }
            }
            WeekCard(nights, night.date, goal) { chosen = it.toEpochDay() }
            Text(
                "The watch estimates sleep from movement and heart rate. Treat the stages as a guide, not a measurement.",
                style = MaterialTheme.typography.labelMedium, color = Fit.Label,
            )
        }
    }
}

/** Seven days ending today; tap a bar to see that night. */
@Composable
private fun WeekCard(nights: List<Night>, selected: LocalDate, goal: Int, onSelect: (LocalDate) -> Unit) {
    val byDate = nights.associateBy { it.date }
    val days = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
    val recorded = days.mapNotNull { byDate[it]?.asleep }
    val top = maxOf(goal * 60, recorded.maxOrNull() ?: 0).toFloat()
    AppCard(padding = 18) {
        Text("Last 7 days", style = MaterialTheme.typography.titleMedium)
        Text(
            if (recorded.isEmpty()) "No nights recorded" else "Average ${duration(recorded.average().toInt())} over ${recorded.size} nights",
            style = MaterialTheme.typography.labelMedium, color = Fit.Label,
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEach { day ->
                val asleep = byDate[day]?.asleep ?: 0
                Column(
                    Modifier.weight(1f).clickable(enabled = asleep > 0) { onSelect(day) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(80.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.width(14.dp).height(if (asleep == 0) 4.dp else (80 * asleep / top).dp)
                                .background(if (asleep == 0) Fit.Raised else if (day == selected) Fit.Lime else Color(0xFF0A84FF), CircleShape),
                        )
                    }
                    Text(day.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelSmall, color = if (day == selected) Fit.Lime else Fit.Label)
                }
            }
        }
    }
}
