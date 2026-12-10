package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pool
import androidx.compose.material.icons.rounded.Rowing
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.MiniBars
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.workout.Workout
import java.time.format.DateTimeFormatter

fun Workout.icon(): ImageVector = when (type) {
    0 -> Icons.AutoMirrored.Rounded.DirectionsWalk
    1, 31 -> Icons.AutoMirrored.Rounded.DirectionsRun
    7, 49 -> Icons.Rounded.Pool
    19 -> Icons.Rounded.Rowing
    else -> Icons.Rounded.FitnessCenter
}

/** "5:02", or "1:05:02" for an hour or more. */
fun clockLength(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    val rest = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, rest) else "%d:%02d".format(minutes, rest)
}

/** Metres under a kilometre, otherwise kilometres with two decimals. */
fun distanceText(metres: Int): Pair<String, String> =
    if (metres < 1000) metres.toString() to "m" else "%.2f".format(metres / 1000.0) to "km"

fun Workout.whenText(): String {
    val start = localTime(startedAt)
    return start.format(DateTimeFormatter.ofPattern("EEE, MMM d · HH:mm"))
}

@Composable
fun WorkoutScreen(connected: Boolean, onOpen: (Long) -> Unit, onStart: (Long) -> Unit = {}, onEdit: (Long) -> Unit = {},
    onPlan: () -> Unit = {}, onCardio: (Long) -> Unit = {}, onEditCardio: (Long) -> Unit = {}, list: LazyListState = rememberLazyListState(),
) {
    val revision by Store.revision.collectAsState()
    val workouts = remember(revision) { Store.workouts() }
    val scope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val weekAgo = System.currentTimeMillis() - 7 * 86_400_000L
    val week = workouts.filter { it.startedAt >= weekAgo }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 150.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AppCard(padding = 18) {
                Text("Last 7 Days", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Stat("Workouts", week.size.toString(), "", Fit.Lime)
                    Stat("Active", (week.sumOf { it.seconds } / 60).toString(), "min", Fit.Green)
                    Stat("Energy", week.sumOf { it.calories }.toString(), "kcal", Fit.Red)
                }
            }
        }
        item {
            Button(
                onClick = {
                    scope.launch {
                        syncing = true
                        val saved = Watch.importWorkouts()
                        result = when {
                            saved > 0 -> "Saved $saved new workout" + if (saved == 1) "." else "s."
                            else -> "No new workouts on the watch."
                        }
                        syncing = false
                    }
                },
                enabled = connected && !syncing,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (syncing) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.Black)
                } else {
                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.size(8.dp))
                Text(if (syncing) "Reading the watch…" else "Sync workouts from watch", style = MaterialTheme.typography.labelLarge)
            }
            val note = result ?: if (!connected) "Connect the watch to read its workouts." else null
            if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = Fit.Label, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        }
        item { PlanCard(onPlan, onStart, onCardio) }
        item { StrengthCards(onStart, onEdit) }
        item { CardioCard(onCardio, onEditCardio) }
        if (workouts.isEmpty()) {
            item {
                AppCard {
                    Text("No workouts yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Record a workout on the watch and save it, then sync. Workouts shorter than about a minute are dropped by the watch.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Fit.Label,
                    )
                }
            }
        }
        items(workouts, key = { it.startedAt }) { workout ->
            WorkoutCard(workout, onClick = { onOpen(workout.startedAt) })
        }
    }
}

@Composable
private fun Stat(label: String, value: String, unit: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        BigNumber(value, unit, color, size = 26)
    }
}

/** The dark green card of the Workout tab: type, when, and the main numbers. */
@Composable
fun WorkoutCard(workout: Workout, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (distance, unit) = distanceText(workout.distance)
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(colors.primaryContainer)
            .clickable(onClick = onClick).padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(workout.icon(), contentDescription = null, tint = colors.primary, modifier = Modifier.size(34.dp))
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(workout.name, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(workout.whenText(), style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            }
            Box(Modifier.size(40.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Stat("Time", clockLength(workout.seconds), "", colors.primary)
            if (workout.distance > 0) Stat("Distance", distance, unit, colors.primary)
            Stat("Energy", workout.calories.toString(), "kcal", colors.primary)
            if (workout.averageHeart > 0) Stat("Avg HR", workout.averageHeart.toString(), "bpm", colors.primary)
        }
    }
}

@Composable
fun WorkoutDetailScreen(startedAt: Long, onBack: () -> Unit) {
    val revision by Store.revision.collectAsState()
    val workout = remember(revision, startedAt) { Store.workouts().firstOrNull { it.startedAt == startedAt } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground) }
        }
        if (workout == null) {
            Text("This workout is no longer stored.", modifier = Modifier.padding(20.dp), color = Fit.Label)
            return@Column
        }
        val (distance, unit) = distanceText(workout.distance)
        val readings = workout.readings
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(workout.icon(), contentDescription = null, tint = Fit.Lime, modifier = Modifier.size(40.dp))
                Spacer(Modifier.size(12.dp))
                Column {
                    Text(workout.name, style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
                    Text(workout.whenText(), style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                }
            }
            AppCard(padding = 18) {
                Text("Workout Time", style = MaterialTheme.typography.labelLarge)
                BigNumber(clockLength(workout.seconds), "", Fit.Lime, size = 44)
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Stat("Energy", workout.calories.toString(), "kcal", Fit.Red)
                    Stat("Steps", "%,d".format(workout.steps), "", Fit.Lavender)
                    Stat("Distance", distance, unit, Fit.Blue)
                }
                if (workout.distance > 0 && workout.seconds > 0) {
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat("Speed", "%.1f".format(workout.distance.toDouble() / workout.seconds * 3.6), "km/h", Fit.Green)
                        if (workout.steps > 0) Stat("Step length", "%.2f".format(workout.distance.toDouble() / workout.steps), "m", Fit.Green)
                    }
                }
            }
            AppCard(padding = 18) {
                Text("Heart Rate", style = MaterialTheme.typography.labelLarge)
                if (readings.isEmpty()) {
                    Text("The watch sent no heart readings for this workout.", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                } else {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat("Average", (if (workout.averageHeart > 0) workout.averageHeart else readings.average().toInt()).toString(), "bpm", Fit.Red)
                        Stat("Lowest", readings.min().toString(), "bpm", Fit.Red)
                        Stat("Highest", readings.max().toString(), "bpm", Fit.Red)
                    }
                    MiniBars(
                        workout.heart.dropWhile { it == 0 }.map { if (it in 30..240) it.toFloat() else 0f }, Fit.Red,
                        labels = listOf("0:00", clockLength(workout.seconds / 2), clockLength(workout.seconds)),
                    )
                }
            }
        }
    }
}
