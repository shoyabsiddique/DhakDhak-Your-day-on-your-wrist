package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.Daily
import site.shoyabsiddique.wristplanner.health.Metrics
import site.shoyabsiddique.wristplanner.health.ScoreMath
import site.shoyabsiddique.wristplanner.health.Standing
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class DailyPage { Vitals, Journal, Cycle, Timeline }

private val longDay = DateTimeFormatter.ofPattern("EEE, d MMM")
private val clockTime = DateTimeFormatter.ofPattern("HH:mm")

/** One vital: today's value (or the latest) against the days before it. */
private data class Vital(val name: String, val unit: String, val color: Color, val value: Int?, val date: LocalDate?, val range: IntRange?, val days: Int) {
    val standing get() = value?.let { Daily.standing(it, range) }
}

private fun vital(name: String, unit: String, color: Color, byDay: Map<LocalDate, Int>): Vital {
    val date = byDay.keys.maxOrNull()
    val past = byDay.filterKeys { it != date }.values.toList()
    return Vital(name, unit, color, date?.let { byDay[it] }, date, Daily.usualRange(past), past.size)
}

private fun vitals(): List<Vital> {
    val since = LocalDate.now().minusDays(29).atStartOfDay().millis()
    fun daily(metric: Metric) = Store.samples(metric, since).groupBy { localTime(it.at).toLocalDate() }
    val heart = daily(Metric.HeartRate)
    val resting = heart.mapNotNull { (date, list) -> Metrics.restingHeart(list)?.takeIf { list.size >= 3 }?.let { date to it } }.toMap()
    val average = { metric: Metric -> daily(metric).mapValues { (_, list) -> list.map { it.value }.average().toInt() } }
    val nights = Store.nights().filter { it.date >= LocalDate.now().minusDays(29) }
    return listOf(
        vital("Resting heart rate", "bpm", Fit.Red, resting),
        vital("Heart rate, daily average", "bpm", Fit.Red, average(Metric.HeartRate)),
        vital("Variability", "ms", Fit.Green, average(Metric.Hrv)),
        vital("Blood oxygen", "%", Fit.Blue, average(Metric.SpO2)),
        vital("Time asleep", "min", SleepBlue, nights.associate { it.date to it.asleep }),
    )
}

private fun sleepScores(): Map<LocalDate, Int> = Store.nights().associate { it.date to ScoreMath.sleep(it, Store.sleepGoal) }

/** Four tiles on the Health tab that lead to the daily-life pages. */
@Composable
fun DailyTiles(onOpen: (DailyPage) -> Unit) {
    val revision by Store.revision.collectAsState()
    val today = LocalDate.now()
    val standings = remember(revision) { vitals().mapNotNull { it.standing } }
    val unusual = standings.count { it == Standing.Low || it == Standing.High }
    val learning = standings.all { it == Standing.Learning }
    val habits = remember(revision) { Store.journal()[today].orEmpty().size }
    val cycle = remember(revision) { if (Store.cycleOn) Daily.cycle(Store.periods(), today) else null }
    val events = remember(revision) { events(today).size }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Vitals", "Against your usual", if (learning) "Learning" else if (unusual == 0) "All usual" else "$unusual unusual", if (unusual > 0) StrainOrange else if (learning) Fit.Label else Fit.Green, Modifier.weight(1f)) { onOpen(DailyPage.Vitals) }
            Tile("Journal", "Habits today", if (habits == 0) "Add" else "$habits logged", Fit.Lime, Modifier.weight(1f)) { onOpen(DailyPage.Journal) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Cycle", if (Store.cycleOn) "Tracking" else "Optional", cycle?.let { "Day ${it.day}" } ?: if (Store.cycleOn) "Add" else "Off", Fit.Red, Modifier.weight(1f)) { onOpen(DailyPage.Cycle) }
            Tile("Timeline", "Today", "$events events", Fit.Blue, Modifier.weight(1f)) { onOpen(DailyPage.Timeline) }
        }
    }
}

@Composable
internal fun Tile(title: String, subtitle: String, value: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    AppCard(modifier = modifier.clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onClick), padding = 14) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(subtitle, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Spacer(Modifier.height(8.dp))
        BigNumber(value, "", color, size = 22)
    }
}

@Composable
fun DailyScreen(page: DailyPage, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(page.name, style = MaterialTheme.typography.displayLarge, color = Color.White)
            when (page) {
                DailyPage.Vitals -> VitalsPage()
                DailyPage.Journal -> JournalPage()
                DailyPage.Cycle -> CyclePage()
                DailyPage.Timeline -> TimelinePage()
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = Fit.Label)

@Composable
private fun ColumnScope.VitalsPage() {
    val revision by Store.revision.collectAsState()
    remember(revision) { vitals() }.forEach { vital ->
        AppCard(padding = 18) {
            Text(vital.name, style = MaterialTheme.typography.labelLarge)
            Text(vital.date?.let { if (it == LocalDate.now()) "Today" else it.format(longDay) } ?: "No data", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            val value = vital.value
            if (vital.unit == "min") BigNumber(value?.let { duration(it) } ?: "–", "", vital.color, size = 34)
            else BigNumber(value?.toString() ?: "–", if (value == null) "" else vital.unit, vital.color, size = 34)
            val standing = vital.standing ?: return@AppCard
            Text(
                standing.label,
                style = MaterialTheme.typography.bodyMedium,
                color = when (standing) { Standing.Usual -> Fit.Green; Standing.Learning -> Fit.Label; else -> StrainOrange },
            )
            val range = vital.range
            Note(
                if (range == null) "${vital.days} of ${Daily.USUAL_NEEDS} earlier days"
                else if (vital.unit == "min") "Usual ${duration(range.first)} to ${duration(range.last)}"
                else "Usual ${range.first} to ${range.last} ${vital.unit}",
            )
        }
    }
    Note("Your usual is the middle of your last 30 days. The watch cannot measure temperature or breathing rate. Not a medical monitor.")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.JournalPage() {
    val revision by Store.revision.collectAsState()
    val today = LocalDate.now()
    var day by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val date = LocalDate.ofEpochDay(day)
    val journal = remember(revision) { Store.journal() }
    val habits = remember(revision) { Store.habits() }
    val chosen = journal[date].orEmpty()
    var custom by remember { mutableStateOf("") }

    DaySwitch(date) { day = it.toEpochDay() }
    AppCard(padding = 18) {
        Text("What did you do?", style = MaterialTheme.typography.titleMedium)
        Note("Tap to log. It saves as you go.")
        FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            habits.forEach { habit ->
                val on = habit in chosen
                Text(
                    habit,
                    Modifier.clip(CircleShape).background(if (on) Fit.Lime else Fit.Raised)
                        .clickable { Store.setHabit(date, habit, !on) }.padding(horizontal = 14.dp, vertical = 9.dp),
                    color = if (on) Color.Black else Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    OutlinedTextField(custom, { custom = it }, label = { Text("Add your own habit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    if (custom.isNotBlank()) {
        FilledTonalButton(onClick = { Store.addHabit(custom.trim()); custom = "" }, modifier = Modifier.fillMaxWidth()) { Text("Add habit") }
    }
    val effects = remember(revision) {
        val scores = Daily.effects(journal, sleepScores()).map { it to "sleep score" }
        val since = today.minusDays(60).atStartOfDay().millis()
        val resting = Store.samples(Metric.HeartRate, since).groupBy { localTime(it.at).toLocalDate() }
            .mapNotNull { (d, list) -> Metrics.restingHeart(list)?.takeIf { list.size >= 3 }?.let { d to it } }.toMap()
        scores + Daily.effects(journal, resting).map { it to "bpm resting" }
    }.filter { it.first.difference != 0 }
    AppCard(padding = 18) {
        Text("What seems to matter", style = MaterialTheme.typography.titleMedium)
        Note("The morning after, with the habit and without")
        if (effects.isEmpty()) {
            Text(
                "Needs at least ${Daily.EFFECT_NEEDS} days with a habit and ${Daily.EFFECT_NEEDS} without, each followed by a recorded morning.",
                style = MaterialTheme.typography.bodyMedium, color = Fit.Label, modifier = Modifier.padding(top = 10.dp),
            )
        }
        effects.take(6).forEach { (effect, what) ->
            // A higher sleep score is good; a higher resting rate is not.
            val good = (effect.difference > 0) == (what == "sleep score")
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(effect.habit, style = MaterialTheme.typography.bodyMedium)
                    Note("${effect.with} days with, ${effect.without} without")
                }
                Text("%+d %s".format(effect.difference, what), style = MaterialTheme.typography.titleMedium, color = if (good) Fit.Green else Fit.Red)
            }
        }
    }
    Note("A pattern in your entries, not proof that one causes the other.")
}

@Composable
private fun DaySwitch(date: LocalDate, onChange: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(date.minusDays(1)) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Day before", tint = Color.White) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(if (date == today) "Today" else date.format(longDay), style = MaterialTheme.typography.titleMedium, color = Color.White)
        }
        IconButton(onClick = { onChange(date.plusDays(1)) }, enabled = date < today) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Day after", tint = if (date < today) Color.White else Fit.Raised)
        }
    }
}

@Composable
private fun ColumnScope.CyclePage() {
    val revision by Store.revision.collectAsState()
    val on = remember(revision) { Store.cycleOn }
    val periods = remember(revision) { Store.periods().sortedDescending() }
    val today = LocalDate.now()
    var day by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    if (!on) {
        AppCard(padding = 18) {
            Text("Cycle tracking is off", style = MaterialTheme.typography.titleMedium)
            Text("Log the first day of each period to see where you are and when the next one is likely. It stays on this phone.", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { Store.cycleOn = true }, modifier = Modifier.fillMaxWidth()) { Text("Turn on") }
        }
        return
    }
    val cycle = Daily.cycle(periods, today)
    if (cycle != null) {
        AppCard(padding = 18) {
            Text("Day of cycle", style = MaterialTheme.typography.labelLarge)
            BigNumber("${cycle.day}", "", Fit.Red, size = 44)
            Text("Next period around ${cycle.next.format(longDay)}", style = MaterialTheme.typography.bodyMedium)
            Note(if (cycle.learned) "Based on your average of ${cycle.length} days" else "Assumes ${cycle.length} days until you log a second period")
        }
    }
    AppCard(padding = 18) {
        Text("Log the first day of a period", style = MaterialTheme.typography.titleMedium)
        DaySwitch(LocalDate.ofEpochDay(day)) { day = it.toEpochDay() }
        Button(onClick = { Store.setPeriod(LocalDate.ofEpochDay(day), true) }, modifier = Modifier.fillMaxWidth()) { Text("Add") }
        periods.take(12).forEach { date ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(date.format(longDay), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = { Store.setPeriod(date, false) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove ${date.format(longDay)}", tint = Fit.Label, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
    Note("An estimate from past dates. Do not use it to prevent or plan a pregnancy.")
    TextButton(onClick = { Store.cycleOn = false }) { Text("Turn tracking off") }
}

private data class Event(val at: Long, val title: String, val detail: String, val color: Color)

/** Everything recorded on one day, oldest first. */
private fun events(date: LocalDate): List<Event> {
    val start = date.atStartOfDay().millis()
    val end = date.plusDays(1).atStartOfDay().millis()
    val list = mutableListOf<Event>()
    Store.nights().firstOrNull { it.date == date }?.let { night ->
        val bed = night.bedtime.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val wake = night.wake.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        list += Event(bed, "Fell asleep", "", SleepBlue)
        list += Event(wake, "Woke up", "${duration(night.asleep)} asleep · score ${ScoreMath.sleep(night, Store.sleepGoal)}", SleepBlue)
    }
    Store.workouts().filter { it.startedAt in start until end }.forEach {
        list += Event(it.startedAt, it.name, "${clockLength(it.seconds)} · ${it.calories} kcal", Fit.Lime)
    }
    val sessions = Store.cardios().associate { it.id to it.name }
    Store.cardioLog().filter { it.second in start until end }.forEach { (id, at) ->
        list += Event(at, sessions[id] ?: "Intervals", "Interval session finished", Fit.Lime)
    }
    Store.sets(start).filter { it.at < end }.groupBy { it.exercise }.forEach { (exercise, sets) ->
        list += Event(sets.first().at, exercise, "${sets.size} " + if (sets.size == 1) "set" else "sets", StrainOrange)
    }
    Store.samples(Metric.Hrv, start).filter { it.at < end }.forEach { list += Event(it.at, "Variability reading", "${it.value} ms", Fit.Green) }
    Store.samples(Metric.SpO2, start).filter { it.at < end }.forEach { list += Event(it.at, "Blood oxygen reading", "${it.value}%", Fit.Blue) }
    val titles = Store.reminders().associate { it.id to it.title }
    Store.marks(start).filter { it.at in start until end && it.status != "snooze" }.forEach {
        val title = titles[it.reminderId] ?: return@forEach
        list += Event(it.at, title, if (it.status == "done") "Done" else "Skipped", Fit.Lavender)
    }
    return list.sortedBy { it.at }
}

@Composable
private fun ColumnScope.TimelinePage() {
    val revision by Store.revision.collectAsState()
    var day by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val date = LocalDate.ofEpochDay(day)
    DaySwitch(date) { day = it.toEpochDay() }
    val events = remember(revision, day) { events(date) }
    val habits = remember(revision, day) { Store.journal()[date].orEmpty() }
    AppCard(padding = 18) {
        if (events.isEmpty()) Text("Nothing recorded on this day.", color = Fit.Label)
        events.forEach { event ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(localTime(event.at).format(clockTime), Modifier.width(52.dp), style = MaterialTheme.typography.labelLarge, color = Fit.Label)
                Box(Modifier.padding(top = 5.dp, end = 12.dp).size(10.dp).background(event.color, CircleShape))
                Column {
                    Text(event.title, style = MaterialTheme.typography.bodyMedium)
                    if (event.detail.isNotEmpty()) Note(event.detail)
                }
            }
        }
    }
    if (habits.isNotEmpty()) {
        AppCard(padding = 18) {
            Text("Journal", style = MaterialTheme.typography.titleMedium)
            Text(habits.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
        }
    }
}
