package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextAlign
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.ui.MiniBars
import java.time.LocalDate
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.ScoreInput
import site.shoyabsiddique.wristplanner.health.ScoreMath
import site.shoyabsiddique.wristplanner.health.Scores
import site.shoyabsiddique.wristplanner.health.Stress
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.ScoreRing
import site.shoyabsiddique.wristplanner.ui.ShareBar
import site.shoyabsiddique.wristplanner.ui.rememberNow
import site.shoyabsiddique.wristplanner.ui.theme.Fit

val SleepBlue = Color(0xFF64D2FF)
val StrainOrange = Color(0xFFFF9F0A)

/** The scores as they stood at [at]; readings after that moment are left out. */
private fun scoresAt(at: Long): Scores {
    val since = at - 28 * 86_400_000L
    val date = localTime(at).toLocalDate()
    return ScoreMath.compute(
        ScoreInput(
            now = at,
            heart = Store.samples(Metric.HeartRate, since).filter { it.at <= at },
            hrv = Store.samples(Metric.Hrv, since).filter { it.at <= at },
            steps = Store.samples(Metric.Steps, since).filter { it.at <= at },
            workouts = Store.workouts().filter { it.startedAt in since..at },
            night = Store.nights().firstOrNull { it.date == date },
            nights = Store.nights().filter { it.date <= date },
            sleepGoalHours = Store.sleepGoal,
            maxHeart = Store.maxHeartRate,
        ),
    )
}

/** Today's scores, worked out again when new readings arrive or the time moves on. */
@Composable
fun rememberScores(): Scores {
    val revision by Store.revision.collectAsState()
    val now = rememberNow()
    return remember(revision, now) { scoresAt(now) }
}

/** One score for each of the last seven days, today last. */
@Composable
private fun rememberWeek(pick: (Scores) -> Float?): List<Pair<LocalDate, Float?>> {
    val revision by Store.revision.collectAsState()
    return remember(revision) {
        val now = System.currentTimeMillis()
        (6L downTo 0L).map { back ->
            val date = LocalDate.now().minusDays(back)
            val end = minOf(now, date.plusDays(1).atStartOfDay().millis() - 1)
            date to pick(scoresAt(end))
        }
    }
}

private fun recoveryWord(score: Int?) = when {
    score == null -> "Needs a night of sleep and a few days of heart readings"
    score >= 67 -> "Ready to push"
    score >= 34 -> "Ready for a normal day"
    else -> "Take it easy today"
}

/** The Summary tab's scores: recovery on its own, strain and stress side by side, then the energy bank. */
@Composable
fun RecoveryCard(scores: Scores, onOpen: () -> Unit) {
    AppCard(modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onOpen), padding = 18) {
        Text("Recovery", style = MaterialTheme.typography.titleMedium)
        Text(recoveryWord(scores.recovery?.score), style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            ScoreRing((scores.recovery?.score ?: 0) / 100f, scores.recovery?.score?.toString() ?: "–", Fit.Green, size = 118.dp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Line("Sleep score", scores.sleep?.toString() ?: "–", "", SleepBlue)
                Line("Variability", scores.recovery?.hrvToday?.toString() ?: "–", "ms", Fit.Green)
                Line("Resting HR", scores.recovery?.restingToday?.toString() ?: "–", "bpm", Fit.Red)
            }
        }
    }
}

@Composable
private fun Line(name: String, value: String, unit: String, color: Color) {
    Column {
        Text(name, style = MaterialTheme.typography.labelLarge)
        BigNumber(value, if (value == "–") "" else unit, color, size = 24)
    }
}

@Composable
fun StrainStressCards(scores: Scores, onStrain: () -> Unit, onStress: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SmallScore(
            "Strain", "Today", scores.strain?.let { "%.1f".format(it) } ?: "–", "/ 21", StrainOrange,
            (scores.strain ?: 0f) / 21f, Modifier.weight(1f).clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onStrain),
        )
        val stress = scores.stress
        SmallScore(
            "Stress", "Last 2 hours", stress?.name ?: "–", "",
            if (stress == Stress.High) Fit.Red else if (stress == Stress.Medium) StrainOrange else Fit.Blue,
            when (stress) { Stress.Low -> 0.25f; Stress.Medium -> 0.6f; Stress.High -> 0.95f; null -> 0f },
            Modifier.weight(1f).clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onStress),
        )
    }
}

@Composable
private fun SmallScore(title: String, subtitle: String, value: String, unit: String, color: Color, share: Float, modifier: Modifier) {
    AppCard(modifier = modifier, padding = 14) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(subtitle, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Spacer(Modifier.height(4.dp))
        BigNumber(value, unit, color)
        Spacer(Modifier.height(10.dp))
        ShareBar(share, color)
    }
}

@Composable
fun EnergyCard(scores: Scores, onOpen: () -> Unit) {
    AppCard(modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onOpen), padding = 18) {
        Text("Energy bank", style = MaterialTheme.typography.titleMedium)
        Text(
            if (scores.energy == null) "Starts after a night of sleep" else "Filled by sleep, spent through the day",
            style = MaterialTheme.typography.labelMedium, color = Fit.Label,
        )
        Spacer(Modifier.height(6.dp))
        BigNumber(scores.energy?.toString() ?: "–", "%", Fit.Lime)
        Spacer(Modifier.height(10.dp))
        ShareBar((scores.energy ?: 0) / 100f, Fit.Lime)
    }
}

enum class ScorePage { Recovery, Strain, Stress, Energy }

/** One page per score: the number, where it came from and how it has moved. */
@Composable
fun ScoreScreen(page: ScorePage, onBack: () -> Unit, onMeasureHrv: () -> Unit) {
    val scores = rememberScores()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (page == ScorePage.Energy) "Energy bank" else page.name, style = MaterialTheme.typography.displayLarge, color = Color.White)
            when (page) {
                ScorePage.Recovery -> RecoveryPage(scores, onMeasureHrv)
                ScorePage.Strain -> StrainPage(scores)
                ScorePage.Stress -> StressPage(scores)
                ScorePage.Energy -> EnergyPage(scores)
            }
        }
    }
}

@Composable
private fun Hero(share: Float, label: String, color: Color, line: String) {
    AppCard(padding = 18) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ScoreRing(share, label, color, size = 180.dp) }
        Spacer(Modifier.height(12.dp))
        Text(line, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = Fit.Label, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RecoveryPage(scores: Scores, onMeasureHrv: () -> Unit) {
    val recovery = scores.recovery
    Hero((recovery?.score ?: 0) / 100f, recovery?.score?.toString() ?: "–", Fit.Green, recoveryWord(recovery?.score))
    AppCard(padding = 18) {
        Text("What it is made of", style = MaterialTheme.typography.titleMedium)
        Part(
            "Variability · 40%", recovery?.hrvToday?.let { "$it ms" },
            recovery?.hrvUsual?.let { "usual $it ms" } ?: "needs a reading today and 5 earlier ones", Fit.Green,
        )
        Part(
            "Resting heart rate · 30%", recovery?.restingToday?.let { "$it bpm" },
            recovery?.restingUsual?.let { "usual $it bpm" } ?: "needs 3 earlier days", Fit.Red,
        )
        Part("Sleep · 30%", scores.sleep?.let { "$it" }, "from last night's length and stages", SleepBlue)
        Spacer(Modifier.height(14.dp))
        Button(onClick = onMeasureHrv, modifier = Modifier.fillMaxWidth()) { Text("Measure variability") }
    }
    WeekBars(rememberWeek { it.recovery?.score?.toFloat() }, 100f, Fit.Green) { "${it.toInt()}" }
    Note("A guide from a wrist watch, not medical advice.")
}

@Composable
private fun StrainPage(scores: Scores) {
    val revision by Store.revision.collectAsState()
    val dayStart = LocalDate.now().atStartOfDay().millis()
    val steps = remember(revision) { Store.latest(Metric.Steps)?.takeIf { it.at >= dayStart }?.value ?: 0 }
    val trained = remember(revision) { Store.workouts().filter { it.startedAt >= dayStart }.sumOf { it.seconds } / 60 }
    val raised = remember(revision, scores.rest) {
        val line = scores.rest + 0.3 * (Store.maxHeartRate - scores.rest)
        Store.samples(Metric.HeartRate, dayStart).filter { it.value >= line }.map { it.at / 300_000 }.toSet().size * 5
    }
    val strain = scores.strain
    Hero(
        (strain ?: 0f) / 21f, strain?.let { "%.1f".format(it) } ?: "–", StrainOrange,
        when {
            strain == null -> "No readings yet today"
            strain < 8 -> "A light day so far"
            strain < 14 -> "A solid day of effort"
            else -> "A very hard day. Give yourself rest"
        },
    )
    AppCard(padding = 18) {
        Text("What added to it today", style = MaterialTheme.typography.titleMedium)
        Part("Steps", "%,d".format(steps), "walking adds a little", Fit.Lavender)
        Part("Raised heart rate", "$raised min", "above ${(scores.rest + 0.3 * (Store.maxHeartRate - scores.rest)).toInt()} bpm", Fit.Red)
        Part("Workouts", "$trained min", "synced from the watch", Fit.Lime)
    }
    WeekBars(rememberWeek { it.strain }, 21f, StrainOrange) { "%.0f".format(it) }
    AppCard(padding = 18) {
        Text("Training load", style = MaterialTheme.typography.titleMedium)
        Text("This week against your last four", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Spacer(Modifier.height(6.dp))
        BigNumber(scores.load?.label ?: "Learning", "", if (scores.load == null) Fit.Label else Fit.Green)
        if (scores.load == null) {
            Text("${scores.days} of ${ScoreMath.LOAD_DAYS_NEEDED} days with heart readings", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        }
    }
    Note("Strain runs from 0 to 21 and gets harder to raise the higher it is.")
}

private fun stressColor(stress: Stress) = when (stress) {
    Stress.Low -> Fit.Blue
    Stress.Medium -> StrainOrange
    Stress.High -> Fit.Red
}

@Composable
private fun StressPage(scores: Scores) {
    val revision by Store.revision.collectAsState()
    val hours = remember(revision) {
        val workouts = Store.workouts()
        Store.samples(Metric.HeartRate, LocalDate.now().atStartOfDay().millis())
            .filter { s -> workouts.none { s.at in it.startedAt..it.endedAt } }
            .groupBy { localTime(it.at).hour }
            .mapValues { entry -> entry.value.map { it.value }.average().toInt() - scores.rest }
    }
    val stress = scores.stress
    AppCard(padding = 18) {
        Text("Last 2 hours", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        BigNumber(stress?.name ?: "–", "", stress?.let(::stressColor) ?: Fit.Label, size = 40)
        Text(
            if (stress == null) "Needs three heart readings from the last two hours. Sync the watch."
            else "Compared with your resting rate of ${scores.rest} bpm",
            style = MaterialTheme.typography.labelMedium, color = Fit.Label,
        )
    }
    AppCard(padding = 18) {
        Text("Today, hour by hour", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val slot = size.width / 24
            val width = slot * 0.5f
            val top = (hours.values.maxOrNull() ?: 0).coerceAtLeast(40).toFloat()
            (0 until 24).forEach { hour ->
                val raised = hours[hour]
                val tall = if (raised == null) 3.dp.toPx() else (raised.coerceAtLeast(0) / top * size.height).coerceAtLeast(6.dp.toPx())
                drawRoundRect(
                    raised?.let { stressColor(ScoreMath.stressOf(it)) } ?: Color(0xFF3A3A3C),
                    topLeft = Offset(hour * slot + (slot - width) / 2, size.height - tall),
                    size = Size(width, tall),
                    cornerRadius = CornerRadius(width / 2),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("12A", "6A", "12P", "6P", "").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Fit.Label) }
        }
        Part("Low", "${hours.values.count { ScoreMath.stressOf(it) == Stress.Low }} h", "under 15 bpm above resting", Fit.Blue)
        Part("Medium", "${hours.values.count { ScoreMath.stressOf(it) == Stress.Medium }} h", "15 to 29 bpm above", StrainOrange)
        Part("High", "${hours.values.count { ScoreMath.stressOf(it) == Stress.High }} h", "30 bpm or more above", Fit.Red)
    }
    Note("Heart rate also rises when you move, eat or feel warm, so read this as a rough sign. Workouts are left out.")
}

@Composable
private fun EnergyPage(scores: Scores) {
    val revision by Store.revision.collectAsState()
    val now = rememberNow()
    val energy = scores.energy
    Hero(
        (energy ?: 0) / 100f, energy?.let { "$it%" } ?: "–", Fit.Lime,
        when {
            energy == null -> "Starts after a night of sleep"
            energy >= 60 -> "Plenty left"
            energy >= 30 -> "Pace yourself"
            else -> "Running low. An early night will help"
        },
    )
    if (energy == null) return
    val hours = scores.hoursAwake ?: 0.0
    val start = scores.recovery?.score ?: scores.sleep ?: 0
    AppCard(padding = 18) {
        Text("How it adds up", style = MaterialTheme.typography.titleMedium)
        Part("Woke up with", "$start", if (scores.recovery != null) "your recovery score" else "your sleep score", Fit.Green)
        Part("Time awake", "−${(ScoreMath.ENERGY_PER_HOUR * hours).roundToInt()}", "${hours.toInt()} h awake", SleepBlue)
        Part("Strain", "−${(ScoreMath.ENERGY_PER_STRAIN * (scores.strain ?: 0f)).roundToInt()}", "today's effort", StrainOrange)
    }
    val day = remember(revision, now) {
        val dayStart = LocalDate.now().atStartOfDay().millis()
        (0 until 24).map { hour ->
            val at = dayStart + (hour + 1) * 3_600_000L - 1
            val past = dayStart + hour * 3_600_000L <= now
            val point = if (past) scoresAt(minOf(at, now)) else null
            if (point?.hoursAwake == null || point.hoursAwake <= 0.0) 0f else point.energy?.toFloat() ?: 0f
        }
    }
    AppCard(padding = 18) {
        Text("Since you woke up", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        MiniBars(day, Fit.Lime, labels = listOf("12A", "6A", "12P", "6P", ""))
    }
    Note("An estimate: it fills with sleep and drains with time awake and effort.")
}

/** Seven bars ending today, each with its value above it. */
@Composable
private fun WeekBars(days: List<Pair<LocalDate, Float?>>, top: Float, color: Color, format: (Float) -> String) {
    AppCard(padding = 18) {
        Text("Last 7 days", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            days.forEach { (date, value) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value?.let(format) ?: "", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    Box(Modifier.height(86.dp).padding(top = 6.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.width(14.dp).height(if (value == null) 4.dp else (80 * (value / top).coerceIn(0.05f, 1f)).dp)
                                .background(if (value == null) Fit.Raised else color, CircleShape),
                        )
                    }
                    Text(date.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelSmall, color = if (date == LocalDate.now()) color else Fit.Label)
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = Fit.Label)

@Composable
private fun Part(name: String, value: String?, note: String, color: Color) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium)
            Text(note, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        }
        BigNumber(value ?: "–", "", color, size = 20)
    }
}
