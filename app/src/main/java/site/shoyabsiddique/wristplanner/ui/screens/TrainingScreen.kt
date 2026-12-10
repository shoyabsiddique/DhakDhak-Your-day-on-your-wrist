package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.strength.Muscle
import site.shoyabsiddique.wristplanner.strength.Planned
import site.shoyabsiddique.wristplanner.strength.Routine
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.ScoreRing
import site.shoyabsiddique.wristplanner.ui.ShareBar
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.workout.Cardio
import site.shoyabsiddique.wristplanner.workout.Plan
import site.shoyabsiddique.wristplanner.workout.Slot
import site.shoyabsiddique.wristplanner.workout.Training
import java.time.LocalDate

private val weekdays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

private fun slotName(slot: Slot): String? =
    if (slot.cardio) Store.cardios().firstOrNull { it.id == slot.id }?.name
    else Store.routines().firstOrNull { it.id == slot.id }?.name

/** Cardio counts once finished; strength once half the planned sets are logged. */
private fun done(slot: Slot, date: LocalDate): Boolean {
    val start = date.atStartOfDay().millis()
    val end = date.plusDays(1).atStartOfDay().millis()
    if (slot.cardio) return Store.cardioLog().any { it.first == slot.id && it.second in start until end }
    val routine = Store.routines().firstOrNull { it.id == slot.id } ?: return false
    val names = routine.exercises.map { it.name }.toSet()
    val logged = Store.sets(start).count { it.at < end && it.exercise in names }
    return logged > 0 && logged * 2 >= routine.exercises.sumOf { it.sets }
}

/** A dark lime row with a play button, as the routines are shown. */
@Composable
private fun StartRow(title: String, detail: String, finished: Boolean, onStart: () -> Unit, onEdit: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(MaterialTheme.shapes.large)
            .background(colors.primaryContainer).clickable(onClick = onStart).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text(detail, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        }
        if (onEdit != null) {
            IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Edit $title", tint = Fit.Label) }
        }
        Box(Modifier.size(40.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (finished) Icons.Rounded.Check else Icons.Rounded.PlayArrow, contentDescription = if (finished) "Done" else "Start", tint = Color.Black, modifier = Modifier.size(22.dp))
        }
    }
}

/** The plan on the Workouts tab: which week it is, the week's days and today's session. */
@Composable
fun PlanCard(onOpen: () -> Unit, onStrength: (Long) -> Unit, onCardio: (Long) -> Unit) {
    val revision by Store.revision.collectAsState()
    val plan = remember(revision) { Store.plan() }
    val today = LocalDate.now()
    AppCard(modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onOpen), padding = 18) {
        Text("Training plan", style = MaterialTheme.typography.titleMedium)
        if (plan == null) {
            Text("Choose what to do on each day of the week", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("Set up a plan") }
            return@AppCard
        }
        val week = Training.week(plan, today)
        Text(
            if (week > plan.weeks) "${plan.name} · finished" else "${plan.name} · week $week of ${plan.weeks}",
            style = MaterialTheme.typography.labelMedium, color = Fit.Label,
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Training.weekDates(today).forEach { date ->
                val slot = plan.days[date.dayOfWeek.value]
                val finished = slot != null && remember(revision) { done(slot, date) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(32.dp).background(
                            if (finished) Fit.Lime else if (slot != null) MaterialTheme.colorScheme.primaryContainer else Fit.Raised,
                            CircleShape,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (finished) Icon(Icons.Rounded.Check, contentDescription = "Done", tint = Color.Black, modifier = Modifier.size(18.dp))
                        else Text(if (slot == null) "" else if (slot.cardio) "C" else "S", style = MaterialTheme.typography.labelMedium, color = Fit.Lime)
                    }
                    Text(date.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelSmall, color = if (date == today) Fit.Lime else Fit.Label)
                }
            }
        }
        val slot = plan.days[today.dayOfWeek.value]
        val name = slot?.let { remember(revision) { slotName(it) } }
        if (slot == null || name == null) {
            Text("Today is a rest day", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
        } else {
            val finished = remember(revision) { done(slot, today) }
            StartRow(name, if (finished) "Done today" else "Today's session", finished, { if (slot.cardio) onCardio(slot.id) else onStrength(slot.id) })
        }
    }
}

/** The interval sessions on the Workouts tab. */
@Composable
fun CardioCard(onStart: (Long) -> Unit, onEdit: (Long) -> Unit) {
    val revision by Store.revision.collectAsState()
    val sessions = remember(revision) { Store.cardios() }
    AppCard(padding = 18) {
        Text("Cardio intervals", style = MaterialTheme.typography.titleMedium)
        Text("Your watch buzzes at every change", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        sessions.forEach {
            StartRow(
                it.name, "${it.rounds} × ${it.work}s on, ${it.rest}s off · ${Training.length(it) / 60} min",
                false, { onStart(it.id) }, { onEdit(it.id) },
            )
        }
        Spacer(Modifier.height(10.dp))
        FilledTonalButton(onClick = { onEdit(0) }, modifier = Modifier.fillMaxWidth()) { Text("New interval session") }
    }
}

/** Builds or changes one interval session. [id] 0 makes a new one. */
@Composable
fun CardioEditScreen(id: Long, onBack: () -> Unit) {
    val existing = remember(id) { Store.cardios().firstOrNull { it.id == id } }
    var session by remember { mutableStateOf(existing ?: Cardio(0, "", 180, 30, 30, 8, 180)) }
    var confirmDelete by remember { mutableStateOf(false) }
    Page(onBack, if (existing == null) "New intervals" else "Edit intervals") {
        OutlinedTextField(session.name, { session = session.copy(name = it) }, label = { Text("Name, like Hill sprints") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        AppCard(padding = 18) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Stepper("Work", "${session.work} s", { session = session.copy(work = (session.work - 5).coerceAtLeast(5)) }, { session = session.copy(work = session.work + 5) })
                Stepper("Rest", "${session.rest} s", { session = session.copy(rest = (session.rest - 5).coerceAtLeast(0)) }, { session = session.copy(rest = session.rest + 5) })
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stepper("Rounds", "${session.rounds}", { session = session.copy(rounds = (session.rounds - 1).coerceAtLeast(1)) }, { session = session.copy(rounds = session.rounds + 1) })
                Stepper("Warm up", "${session.warmup / 60} min", { session = session.copy(warmup = (session.warmup - 60).coerceAtLeast(0)) }, { session = session.copy(warmup = session.warmup + 60) })
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stepper("Cool down", "${session.cooldown / 60} min", { session = session.copy(cooldown = (session.cooldown - 60).coerceAtLeast(0)) }, { session = session.copy(cooldown = session.cooldown + 60) })
            }
        }
        Text("Total ${clockLength(Training.length(session))}", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
        Button(
            onClick = {
                Store.saveCardio(session.copy(id = existing?.id ?: System.currentTimeMillis(), name = session.name.trim().ifEmpty { "My intervals" }))
                onBack()
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Save") }
        if (existing != null) {
            TextButton(
                onClick = {
                    if (confirmDelete) {
                        Store.deleteCardio(existing.id)
                        onBack()
                    } else confirmDelete = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (confirmDelete) "Tap again to delete" else "Delete session", color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** Runs an interval session. The count is kept from the clock, so it stays right if the screen sleeps. */
@Composable
fun CardioRunScreen(id: Long, onBack: () -> Unit) {
    val session = remember(id) { Store.cardios().firstOrNull { it.id == id } }
    if (session == null) {
        Page(onBack, "Intervals") { Text("This session is no longer saved.", color = Fit.Label) }
        return
    }
    val phases = remember(session) { Training.phases(session) }
    // Milliseconds already run, plus the moment the present stretch began (0 while paused).
    var banked by rememberSaveable { mutableLongStateOf(0L) }
    var since by rememberSaveable { mutableLongStateOf(0L) }
    var announced by rememberSaveable { mutableIntStateOf(-1) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var finished by rememberSaveable { mutableStateOf(false) }
    fun elapsed(at: Long) = ((banked + if (since > 0) at - since else 0L) / 1000).toInt()

    LaunchedEffect(since) {
        while (since > 0) {
            now = System.currentTimeMillis()
            val position = Training.position(phases, elapsed(now))
            if (position == null) {
                since = 0
                finished = true
                Store.logCardio(session.id, now)
                Watch.buzz("${session.name} done")
            } else if (position.first != announced) {
                announced = position.first
                val phase = phases[position.first]
                Watch.buzz("${phase.name} ${clockLength(phase.seconds)}")
            }
            delay(200)
        }
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val position = Training.position(phases, elapsed(now))
    Page(onBack, session.name) {
        if (finished || position == null) {
            AppCard(padding = 18) {
                Text("Done", style = MaterialTheme.typography.titleMedium)
                BigNumber(clockLength(Training.length(session)), "", Fit.Lime, size = 44)
                Text("Saved to your timeline and plan.", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            }
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Close") }
            return@Page
        }
        val (index, left) = position
        val phase = phases[index]
        val color = if (phase.name == "Go") Fit.Lime else if (phase.name == "Rest") Fit.Blue else Fit.Green
        AppCard(padding = 18) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ScoreRing(left / phase.seconds.toFloat(), clockLength(left), color, size = 220.dp)
            }
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(phase.name, style = MaterialTheme.typography.headlineLarge, color = color)
                Text(
                    if (phase.round > 0) "Round ${phase.round} of ${session.rounds}" else "${session.rounds} rounds",
                    style = MaterialTheme.typography.bodyMedium, color = Fit.Label,
                )
                phases.getOrNull(index + 1)?.let {
                    Text("Next: ${it.name} ${clockLength(it.seconds)}", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                }
            }
            Spacer(Modifier.height(14.dp))
            ShareBar(elapsed(now) / Training.length(session).toFloat(), color)
        }
        Button(
            onClick = {
                val at = System.currentTimeMillis()
                if (since > 0) {
                    banked += at - since
                    since = 0
                } else since = at
                now = at
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (since > 0) "Pause" else if (banked > 0) "Resume" else "Start") }
        FilledTonalButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("End without saving") }
    }
}

/** Sets what happens on each weekday, from scratch or from a ready-made start. */
@Composable
fun PlanScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsState()
    val existing = remember { Store.plan() }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var weeks by remember { mutableIntStateOf(existing?.weeks ?: 8) }
    var days by remember { mutableStateOf(existing?.days ?: emptyMap()) }
    var confirmStop by remember { mutableStateOf(false) }
    val routines = remember(revision) { Store.routines() }
    val cardios = remember(revision) { Store.cardios() }
    // Tapping a day steps through rest, each routine, then each interval session.
    val choices: List<Pair<Slot?, String>> = listOf<Pair<Slot?, String>>(null to "Rest") +
        routines.map { Slot(false, it.id) to it.name } + cardios.map { Slot(true, it.id) to it.name }

    Page(onBack, "Training plan") {
        if (existing == null && days.isEmpty()) {
            AppCard(padding = 18) {
                Text("Start from a ready plan", style = MaterialTheme.typography.titleMedium)
                Text("You can change any day afterwards", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                StartRow("3-day full body", "Mon, Wed, Fri · adds two routines", false, {
                    val (a, b) = fullBody()
                    name = "Full body"
                    days = mapOf(1 to Slot(false, a), 3 to Slot(false, b), 5 to Slot(false, a))
                })
                StartRow("Run starter", "Tue, Thu, Sat · run and walk", false, {
                    name = "Run starter"
                    val run = Slot(true, Training.presets.first().id)
                    days = mapOf(2 to run, 4 to run, 6 to run)
                })
            }
        }
        OutlinedTextField(name, { name = it }, label = { Text("Plan name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        AppCard(padding = 18) {
            Text("Your week", style = MaterialTheme.typography.titleMedium)
            Text("Tap a day to change what it holds", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            weekdays.forEachIndexed { i, day ->
                val slot = days[i + 1]
                val label = choices.firstOrNull { it.first == slot }?.second ?: "Rest"
                Row(
                    Modifier.fillMaxWidth().clickable {
                        val next = choices[(choices.indexOfFirst { it.first == slot } + 1) % choices.size].first
                        days = if (next == null) days - (i + 1) else days + (i + 1 to next)
                    }.padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(day, style = MaterialTheme.typography.bodyLarge)
                    Text(label, style = MaterialTheme.typography.titleMedium, color = if (slot == null) Fit.Label else Fit.Lime)
                }
            }
        }
        AppCard(padding = 18) {
            Stepper("Weeks", "$weeks", { weeks = (weeks - 1).coerceAtLeast(1) }, { weeks++ }, Modifier.fillMaxWidth())
        }
        Button(
            onClick = {
                Store.savePlan(Plan(name.trim().ifEmpty { "My plan" }, existing?.start ?: LocalDate.now(), weeks, days))
                onBack()
            },
            enabled = days.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Save plan") }
        if (existing != null) {
            TextButton(
                onClick = {
                    if (confirmStop) {
                        Store.savePlan(null)
                        onBack()
                    } else confirmStop = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (confirmStop) "Tap again to remove the plan" else "Remove plan", color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** The two routines of the ready-made strength plan, saved the first time it is chosen. Returns their ids. */
private fun fullBody(): Pair<Long, Long> {
    fun routine(id: Long, name: String, vararg exercises: Planned): Long {
        if (Store.routines().none { it.id == id }) Store.saveRoutine(Routine(id, name, exercises.toList()))
        return id
    }
    val a = routine(
        10, "Full body A",
        Planned("Squat", Muscle.Legs, 3, 8, 20.0, 120),
        Planned("Bench press", Muscle.Chest, 3, 8, 20.0, 90),
        Planned("Barbell row", Muscle.Back, 3, 8, 20.0, 90),
        Planned("Plank", Muscle.Core, 3, 30, 0.0, 60),
    )
    val b = routine(
        11, "Full body B",
        Planned("Deadlift", Muscle.Back, 3, 5, 40.0, 120),
        Planned("Overhead press", Muscle.Shoulders, 3, 8, 20.0, 90),
        Planned("Lunge", Muscle.Legs, 3, 10, 0.0, 90),
        Planned("Crunch", Muscle.Core, 3, 15, 0.0, 60),
    )
    return a to b
}
