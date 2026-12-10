package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.strength.Freshness
import site.shoyabsiddique.wristplanner.strength.Muscle
import site.shoyabsiddique.wristplanner.strength.Planned
import site.shoyabsiddique.wristplanner.strength.Routine
import site.shoyabsiddique.wristplanner.strength.SetLog
import site.shoyabsiddique.wristplanner.strength.Strength
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.ShareBar
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import site.shoyabsiddique.wristplanner.watch.Watch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val shortDay = DateTimeFormatter.ofPattern("d MMM")

private fun freshColor(state: Freshness) = when (state) {
    Freshness.Fresh -> Fit.Green
    Freshness.Recovering -> StrainOrange
    Freshness.Tired -> Fit.Red
}

/** The strength block on the Workouts tab: routines to start, and how rested each muscle is. */
@Composable
fun StrengthCards(onStart: (Long) -> Unit, onEdit: (Long) -> Unit) {
    val revision by Store.revision.collectAsState()
    val routines = remember(revision) { Store.routines() }
    val now = System.currentTimeMillis()
    val recent = remember(revision) { Store.sets(now - 3 * 86_400_000L) }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppCard(padding = 18) {
            Text("Strength", style = MaterialTheme.typography.titleMedium)
            Text(
                if (routines.isEmpty()) "Build a routine with sets, reps and rest" else "Your routines",
                style = MaterialTheme.typography.labelMedium, color = Fit.Label,
            )
            routines.forEach { routine ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp).clip(MaterialTheme.shapes.large)
                        .background(colors.primaryContainer).clickable { onStart(routine.id) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(routine.name, style = MaterialTheme.typography.titleLarge, color = Color.White)
                        Text(
                            "${routine.exercises.size} exercises · ${routine.exercises.sumOf { it.sets }} sets",
                            style = MaterialTheme.typography.labelMedium, color = Fit.Label,
                        )
                    }
                    IconButton(onClick = { onEdit(routine.id) }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit ${routine.name}", tint = Fit.Label)
                    }
                    Box(Modifier.size(40.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Start", tint = Color.Black, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = { onEdit(0) }, modifier = Modifier.fillMaxWidth()) { Text("New routine") }
        }
        if (recent.isNotEmpty()) {
            AppCard(padding = 18) {
                Text("Muscle freshness", style = MaterialTheme.typography.titleMedium)
                Text("From the sets you logged", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                Muscle.entries.forEach { muscle ->
                    val share = Strength.freshness(recent, muscle, now)
                    val state = Strength.state(share)
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(muscle.name, style = MaterialTheme.typography.bodyMedium)
                        Text(state.name, style = MaterialTheme.typography.bodyMedium, color = freshColor(state))
                    }
                    ShareBar(share / 100f, freshColor(state))
                }
            }
        }
    }
}

@Composable
internal fun Page(onBack: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.displayLarge, color = Color.White)
            content()
        }
    }
}

@Composable
internal fun Stepper(label: String, value: String, onLess: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Round(Icons.Rounded.Remove, "Less $label", onLess)
            Box(Modifier.width(64.dp), contentAlignment = Alignment.Center) { Text(value, style = MaterialTheme.typography.titleLarge) }
            Round(Icons.Rounded.Add, "More $label", onMore)
        }
    }
}

@Composable
private fun Round(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(Fit.Raised).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(20.dp)) }
}

private fun weightText(weight: Double) = if (weight <= 0) "Body" else "${Strength.kg(weight)} kg"

/** Builds or changes one routine. [id] 0 makes a new one. */
@Composable
fun RoutineScreen(id: Long, onBack: () -> Unit) {
    val existing = remember(id) { Store.routines().firstOrNull { it.id == id } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var exercises by remember { mutableStateOf(existing?.exercises ?: emptyList()) }
    var picking by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (picking) {
        androidx.activity.compose.BackHandler { picking = false }
        ExercisePicker(onBack = { picking = false }) { chosen, muscle ->
            exercises = exercises + Planned(chosen, muscle, 3, 10, if (Strength.library.any { it.name == chosen && it.barbell }) Strength.BAR else 0.0, 90)
            picking = false
        }
        return
    }

    Page(onBack, if (existing == null) "New routine" else "Edit routine") {
        OutlinedTextField(name, { name = it }, label = { Text("Name, like Push day") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        exercises.forEachIndexed { index, planned ->
            fun change(next: Planned) { exercises = exercises.toMutableList().also { it[index] = next } }
            AppCard(padding = 18) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(planned.name, style = MaterialTheme.typography.titleMedium)
                        Text(planned.muscle.name, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                    }
                    IconButton(onClick = { exercises = exercises.filterIndexed { i, _ -> i != index } }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove ${planned.name}", tint = Fit.Label)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Stepper("Sets", "${planned.sets}", { change(planned.copy(sets = (planned.sets - 1).coerceAtLeast(1))) }, { change(planned.copy(sets = planned.sets + 1)) })
                    Stepper("Reps", "${planned.reps}", { change(planned.copy(reps = (planned.reps - 1).coerceAtLeast(1))) }, { change(planned.copy(reps = planned.reps + 1)) })
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Stepper("Weight", weightText(planned.weight), { change(planned.copy(weight = (planned.weight - 2.5).coerceAtLeast(0.0))) }, { change(planned.copy(weight = planned.weight + 2.5)) })
                    Stepper("Rest", "${planned.rest} s", { change(planned.copy(rest = (planned.rest - 15).coerceAtLeast(15))) }, { change(planned.copy(rest = planned.rest + 15)) })
                }
            }
        }
        FilledTonalButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text("Add exercise") }
        Button(
            onClick = {
                Store.saveRoutine(Routine(existing?.id ?: System.currentTimeMillis(), name.trim().ifEmpty { "My routine" }, exercises))
                onBack()
            },
            enabled = exercises.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Save routine") }
        if (existing != null) {
            TextButton(
                onClick = {
                    if (confirmDelete) {
                        Store.deleteRoutine(existing.id)
                        onBack()
                    } else confirmDelete = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (confirmDelete) "Tap again to delete. Logged sets are kept." else "Delete routine", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun ExercisePicker(onBack: () -> Unit, onPick: (String, Muscle) -> Unit) {
    var custom by remember { mutableStateOf("") }
    var muscle by remember { mutableStateOf(Muscle.Chest) }
    Page(onBack, "Add exercise") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Muscle.entries.forEach { m ->
                Text(
                    m.name,
                    Modifier.clip(CircleShape).background(if (m == muscle) Fit.Lime else Fit.Raised).clickable { muscle = m }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    color = if (m == muscle) Color.Black else Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        AppCard(padding = 18) {
            Strength.library.filter { it.muscle == muscle }.forEach {
                Text(it.name, Modifier.fillMaxWidth().clickable { onPick(it.name, it.muscle) }.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        OutlinedTextField(custom, { custom = it }, label = { Text("Or type your own (${muscle.name.lowercase()})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = { onPick(custom.trim(), muscle) }, enabled = custom.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Add my exercise") }
    }
}

/** A routine being done: log each set, rest, move on. */
@Composable
fun SessionScreen(id: Long, onBack: () -> Unit, onProgress: (String) -> Unit) {
    val revision by Store.revision.collectAsState()
    val routine = remember(revision, id) { Store.routines().firstOrNull { it.id == id } }
    val dayStart = LocalDate.now().atStartOfDay().millis()
    val today = remember(revision) { Store.sets(dayStart) }
    if (routine == null || routine.exercises.isEmpty()) {
        Page(onBack, "Routine") { Text("This routine is no longer saved.", color = Fit.Label) }
        return
    }
    fun done(planned: Planned) = today.filter { it.exercise == planned.name }

    var chosen by rememberSaveable { mutableIntStateOf(-1) }
    val unfinished = routine.exercises.indexOfFirst { done(it).size < it.sets }
    val index = if (chosen in routine.exercises.indices) chosen else unfinished.coerceAtLeast(0)
    val planned = routine.exercises[index]
    val logged = done(planned)

    // Start from the last set done, otherwise from the plan.
    var weight by remember(index) { mutableStateOf(logged.lastOrNull()?.weight ?: planned.weight) }
    var reps by remember(index) { mutableIntStateOf(logged.lastOrNull()?.reps ?: planned.reps) }

    var restUntil by rememberSaveable { mutableLongStateOf(0L) }
    var restFor by rememberSaveable { mutableIntStateOf(planned.rest) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(restUntil) {
        if (restUntil <= System.currentTimeMillis()) return@LaunchedEffect
        while (System.currentTimeMillis() < restUntil) {
            now = System.currentTimeMillis()
            delay(200)
        }
        now = System.currentTimeMillis()
        Watch.restOver()
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val left = ((restUntil - now + 999) / 1000).coerceAtLeast(0).toInt()

    Page(onBack, planned.name) {
        Text("${routine.name} · exercise ${index + 1} of ${routine.exercises.size}", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            routine.exercises.forEachIndexed { i, e ->
                val complete = done(e).size >= e.sets
                Text(
                    if (complete) "✓ ${e.name}" else e.name,
                    Modifier.clip(CircleShape).background(if (i == index) Fit.Lime else Fit.Raised).clickable { chosen = i }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    color = if (i == index) Color.Black else Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (left > 0) {
            AppCard(padding = 18, color = MaterialTheme.colorScheme.primaryContainer) {
                Text("Rest", style = MaterialTheme.typography.titleMedium)
                Text("Your watch buzzes at zero", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BigNumber(clockLength(left), "", Fit.Lime, size = 64) }
                ShareBar(left / restFor.coerceAtLeast(1).toFloat(), Fit.Lime)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { restUntil += 30_000; restFor += 30 }, modifier = Modifier.weight(1f)) { Text("+30 s") }
                    Button(onClick = { restUntil = 0 }, modifier = Modifier.weight(1f)) { Text("Skip rest") }
                }
            }
        }
        AppCard(padding = 18) {
            Text("Sets", style = MaterialTheme.typography.titleMedium)
            Text("${logged.size} of ${planned.sets} done · plan ${planned.reps} reps, ${weightText(planned.weight)}", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            logged.forEachIndexed { i, set ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Fit.Lime, modifier = Modifier.size(20.dp))
                    Text("Set ${i + 1}", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
                    Text("${weightText(set.weight)} × ${set.reps}", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { Store.deleteSet(set) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove set ${i + 1}", tint = Fit.Label, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stepper("Weight", weightText(weight), { weight = (weight - 2.5).coerceAtLeast(0.0) }, { weight += 2.5 })
                Stepper("Reps", "$reps", { reps = (reps - 1).coerceAtLeast(1) }, { reps++ })
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    Store.logSet(SetLog(System.currentTimeMillis(), planned.name, planned.muscle, weight, reps))
                    chosen = index
                    // Move on once this exercise has all its sets.
                    if (logged.size + 1 >= planned.sets) {
                        val next = routine.exercises.indices.firstOrNull { it != index && done(routine.exercises[it]).size < routine.exercises[it].sets }
                        if (next != null) chosen = next
                    }
                    restFor = planned.rest
                    now = System.currentTimeMillis()
                    restUntil = now + planned.rest * 1000L
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Log set ${logged.size + 1}") }
        }
        if (Strength.library.any { it.name == planned.name && it.barbell }) PlateCard(weight)
        FilledTonalButton(onClick = { onProgress(planned.name) }, modifier = Modifier.fillMaxWidth()) { Text("Progress and records") }
    }
}

@Composable
private fun PlateCard(total: Double) {
    val plates = Strength.platesPerSide(total)
    AppCard(padding = 18) {
        Text("Plate calculator", style = MaterialTheme.typography.titleMedium)
        Text("${Strength.kg(total)} kg on a 20 kg bar", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Canvas(Modifier.fillMaxWidth().height(90.dp).padding(top = 10.dp)) {
            val mid = size.height / 2
            drawRoundRect(Color(0xFF636366), Offset(size.width * 0.1f, mid - 3.dp.toPx()), Size(size.width * 0.8f, 6.dp.toPx()))
            val width = 12.dp.toPx()
            val gap = 3.dp.toPx()
            plates.take(8).forEachIndexed { i, plate ->
                val tall = size.height * (0.35f + 0.65f * (plate / 25).toFloat())
                val color = if (plate >= 20) Fit.Blue else if (plate >= 10) Fit.Green else Fit.Lime
                val inner = size.width * 0.28f - i * (width + gap)
                listOf(inner - width, size.width - inner).forEach { x ->
                    drawRoundRect(color, Offset(x, mid - tall / 2), Size(width, tall), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                }
            }
        }
        Text(
            if (plates.isEmpty()) "Just the bar" else "Each side: " + plates.joinToString(" + ") { Strength.kg(it) } + " kg",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** How one exercise has gone: estimated one-rep max by day, and the records. */
@Composable
fun ExerciseScreen(name: String, onBack: () -> Unit) {
    val revision by Store.revision.collectAsState()
    val sets = remember(revision) { Store.sets(0).filter { it.exercise == name } }
    val days = sets.groupBy { localTime(it.at).toLocalDate() }
    val weighted = sets.any { it.weight > 0 }
    // Bodyweight exercises are compared by reps.
    fun score(list: List<SetLog>) = if (weighted) list.maxOf { Strength.oneRepMax(it.weight, it.reps) } else list.maxOf { it.reps }.toDouble()
    Page(onBack, name) {
        if (sets.isEmpty()) {
            AppCard(padding = 18) { Text("Log a set to start tracking this exercise.", color = Fit.Label) }
            return@Page
        }
        val points = days.entries.sortedBy { it.key }.takeLast(10)
        val top = points.maxOf { score(it.value) }.coerceAtLeast(1.0)
        AppCard(padding = 18) {
            Text(if (weighted) "Estimated one-rep max" else "Most reps in a set", style = MaterialTheme.typography.titleMedium)
            BigNumber("%.0f".format(score(points.last().value)), if (weighted) "kg" else "reps", Fit.Lime, size = 40)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                points.forEach { (date, list) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("%.0f".format(score(list)), style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.width(14.dp).height((90 * score(list) / top).dp.coerceAtLeast(6.dp)).background(Fit.Lime, CircleShape))
                        Text(date.format(shortDay), style = MaterialTheme.typography.labelSmall, color = Fit.Label, maxLines = 1)
                    }
                }
                // Keeps a first session from stretching across the card.
                repeat((5 - points.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
            }
        }
        AppCard(padding = 18) {
            Text("Personal records", style = MaterialTheme.typography.titleMedium)
            if (weighted) {
                val heaviest = sets.maxWith(compareBy<SetLog> { it.weight }.thenBy { it.reps })
                val best = sets.maxBy { Strength.oneRepMax(it.weight, it.reps) }
                Record("Heaviest", "${weightText(heaviest.weight)} × ${heaviest.reps}", heaviest)
                Record("Best set", "${weightText(best.weight)} × ${best.reps}", best)
            }
            val most = sets.maxBy { it.reps }
            Record("Most reps", "${most.reps}", most)
        }
        AppCard(padding = 18) {
            Text("History", style = MaterialTheme.typography.titleMedium)
            days.entries.sortedByDescending { it.key }.take(15).forEach { (date, list) ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Text(date.format(shortDay), Modifier.width(64.dp), style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                    Text(list.joinToString("  ") { if (it.weight > 0) "${Strength.kg(it.weight)}×${it.reps}" else "${it.reps}" }, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun Record(label: String, value: String, set: SetLog) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(localTime(set.at).toLocalDate().format(shortDay), style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        }
        Text(value, style = MaterialTheme.typography.titleLarge, color = Fit.Lime)
    }
}
