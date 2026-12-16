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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.Night
import site.shoyabsiddique.wristplanner.health.SleepHeart
import site.shoyabsiddique.wristplanner.health.Stage
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.Interactive
import site.shoyabsiddique.wristplanner.ui.blockAt
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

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

private const val HEART_GAP = 20 * 60_000L
private const val HEART_REACH = 5 * 60_000L

/**
 * The night as steps between the four stages. Tap a block to read it, pinch to look closer.
 * With [heart] readings, they are drawn across the stages on their own scale.
 */
@Composable
private fun Hypnogram(night: Night, heart: List<Sample>) {
    val begins = night.bedtime.millis()
    val lowest = heart.minOfOrNull { it.value } ?: 0
    val highest = heart.maxOfOrNull { it.value } ?: 0
    val segments = night.segments
    val lengths = segments.map { it.minutes }
    val total = lengths.sum().coerceAtLeast(1)
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall
    fun time(fraction: Float) = at(night.bedtime.plusMinutes((fraction * total).toLong()))
    Interactive(
        key = night.date, count = segments.size, narrowest = 45f / total, height = 232.dp,
        indexAt = { blockAt(lengths, it) },
        read = {
            val s = segments[it]
            // A short stage may fall between readings, so the nearest five minutes either side count too.
            val beats = SleepHeart.average(heart, s.start.millis(), s.end.millis())
                ?: SleepHeart.average(heart, s.start.millis() - HEART_REACH, s.end.millis() + HEART_REACH)
            "${s.stage.label} · ${at(s.start)}–${at(s.end)} · ${s.minutes} min" + (beats?.let { b -> " · $b bpm" } ?: "")
        },
        edge = ::time,
        labels = listOf("Asleep ${at(night.bedtime)}", "Woke ${at(night.wake)}"),
    ) { window, chosen ->
        val axis = 16.dp.toPx()
        val lane = (size.height - axis) / lanes.size
        val bar = 24.dp.toPx()
        fun x(minute: Float) = (minute / total - window.low) / window.width * size.width
        fun top(stage: Stage) = lanes.indexOf(stage) * lane + lane - bar - 4.dp.toPx()
        fun middle(stage: Stage) = top(stage) + bar / 2

        lanes.forEach { stage ->
            drawRoundRect(Color(0xFF242426), Offset(0f, top(stage)), Size(size.width, bar), CornerRadius(6.dp.toPx()))
        }

        // Hour lines, thinned out when many are on screen.
        val every = if (window.width * total > 6 * 60) 2 else 1
        var hour = night.bedtime.truncatedTo(ChronoUnit.HOURS).plusHours(1)
        while (hour < night.wake) {
            val at = x(Duration.between(night.bedtime, hour).toMinutes().toFloat())
            if (hour.hour % every == 0 && at in 0f..size.width) {
                drawLine(Color.White.copy(alpha = 0.08f), Offset(at, 0f), Offset(at, size.height - axis), 1.dp.toPx())
                val label = measurer.measure("%02d:00".format(hour.hour), small.copy(color = Fit.Label))
                val left = (at - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
                drawText(label, topLeft = Offset(left, size.height - label.size.height))
            }
            hour = hour.plusHours(1)
        }

        // After the hour lines, on the card's colour, so none of them crosses a name.
        lanes.forEachIndexed { i, stage ->
            drawText(measurer, "${stage.label}  ", Offset(0f, i * lane + 2.dp.toPx()), small.copy(color = stageColor(stage), background = Fit.Card))
        }

        clipRect {
            var minute = 0
            segments.forEachIndexed { i, segment ->
                val left = x(minute.toFloat())
                minute += segment.minutes
                // A short stage still gets a mark wide enough to see and follow.
                val width = (x(minute.toFloat()) - left).coerceAtLeast(2.5.dp.toPx())
                segments.getOrNull(i + 1)?.let { next ->
                    val from = middle(segment.stage)
                    val to = middle(next.stage)
                    drawLine(
                        Brush.verticalGradient(listOf(stageColor(segment.stage), stageColor(next.stage)), from, to),
                        Offset(x(minute.toFloat()), from), Offset(x(minute.toFloat()), to),
                        strokeWidth = 1.5.dp.toPx(), alpha = 0.55f,
                    )
                }
                drawRoundRect(
                    // The stages step back when the heart line is over them.
                    if (i == chosen) Color.White else stageColor(segment.stage).copy(alpha = if (heart.isEmpty()) 1f else 0.5f),
                    Offset(left, top(segment.stage)), Size(width, bar),
                    CornerRadius(minOf(5.dp.toPx(), width / 2)),
                )
            }

            val floor = size.height - axis - 8.dp.toPx()
            val ceiling = 18.dp.toPx()
            fun point(sample: Sample) = Offset(
                x((sample.at - begins) / 60_000f),
                floor - (sample.value - lowest) / (highest - lowest).coerceAtLeast(1).toFloat() * (floor - ceiling),
            )
            SleepHeart.runs(heart, HEART_GAP).forEach { run ->
                if (run.size == 1) {
                    drawCircle(Fit.Red, 3.dp.toPx(), point(run.first()))
                } else {
                    val path = Path().apply {
                        moveTo(point(run.first()).x, point(run.first()).y)
                        run.drop(1).forEach { lineTo(point(it).x, point(it).y) }
                    }
                    // A dark edge keeps the line clear of the blocks under it.
                    drawPath(path, Fit.Card, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(path, Fit.Red, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
        if (heart.isNotEmpty()) {
            listOf(highest to 0f, lowest to size.height - axis - 16.dp.toPx()).forEach { (value, top) ->
                val label = measurer.measure("$value bpm", small.copy(color = Fit.Red, background = Fit.Card))
                drawText(label, topLeft = Offset(size.width - label.size.width, top))
            }
        }
    }
}

@Composable
fun SleepScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsState()
    val nights = remember(revision) { Store.nights() }
    val goal = remember(revision) { Store.sleepGoal }
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    val night = nights.firstOrNull { it.date.toEpochDay() == chosen } ?: nights.firstOrNull()
    var overlay by remember { mutableStateOf(Store.sleepHeart) }
    val heart = remember(revision, night) {
        if (night == null) emptyList()
        else Store.samples(Metric.HeartRate, night.bedtime.millis()).filter { it.at <= night.wake.millis() }
    }
    val shown = if (overlay) heart else emptyList()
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
                Spacer(Modifier.height(12.dp))
                Text(
                    if (overlay) "♥  Hide heart rate" else "♥  Show heart rate",
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Fit.Raised)
                        .clickable { overlay = !overlay; Store.sleepHeart = overlay }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge, color = if (overlay) Fit.Red else Color.White,
                )
                if (overlay) {
                    val average = heart.takeIf { it.isNotEmpty() }?.map { it.value }?.average()?.let { Math.round(it) }
                    Text(
                        if (average == null) "No heart readings were saved for this night."
                        else "Average $average bpm · lowest ${heart.minOf { it.value }} at ${at(localTime(heart.minBy { it.value }.at))}",
                        style = MaterialTheme.typography.labelMedium, color = Fit.Label, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Hypnogram(night, shown)
            }
            AppCard(padding = 18) {
                Text("Stages", style = MaterialTheme.typography.titleMedium)
                val whole = night.segments.sumOf { it.minutes }.coerceAtLeast(1)
                lanes.forEach { stage ->
                    val minutes = night.minutes(stage)
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(stageColor(stage), CircleShape))
                        Text(stage.label, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
                        // With the overlay on, each stage also gets the heart rate it averaged.
                        val beats = night.segments.filter { it.stage == stage }
                            .flatMap { s -> shown.filter { it.at >= s.start.millis() && it.at < s.end.millis() } }
                        val rate = if (beats.isEmpty()) "" else "${Math.round(beats.map { it.value }.average())} bpm   "
                        Text("$rate${duration(minutes)}  ${Math.round(minutes * 100f / whole)}%", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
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
