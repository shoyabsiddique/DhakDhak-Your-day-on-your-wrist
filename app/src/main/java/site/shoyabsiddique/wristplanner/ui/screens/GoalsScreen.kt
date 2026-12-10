package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.Zone
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import site.shoyabsiddique.wristplanner.widget.Widgets

@Composable
fun GoalsScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsState()
    val steps = remember(revision) { Store.stepGoal }
    val hours = remember(revision) { Store.readingGoal }
    val max = remember(revision) { Store.maxHeartRate }
    val sleep = remember(revision) { Store.sleepGoal }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Goals", style = MaterialTheme.typography.displayLarge, color = Color.White)
            Goal("Move", "Step goal", "%,d".format(steps), "steps", Fit.Red, "Closes the outer ring.",
                onLess = { Store.stepGoal = (steps - 500).coerceAtLeast(1_000); Widgets.refresh() },
                onMore = { Store.stepGoal = (steps + 500).coerceAtMost(40_000); Widgets.refresh() })
            Goal("Readings", "Hours with a reading", hours.toString(), "hrs", Fit.Blue, "Closes the inner ring. Counts hours of the day with a heart rate reading.",
                onLess = { Store.readingGoal = (hours - 1).coerceAtLeast(1); Widgets.refresh() },
                onMore = { Store.readingGoal = (hours + 1).coerceAtMost(24); Widgets.refresh() })
            Goal("Sleep", "Time asleep", sleep.toString(), "hrs", Color(0xFF64D2FF), "Compared with each night on the Sleep screen.",
                onLess = { Store.sleepGoal = (sleep - 1).coerceAtLeast(4) },
                onMore = { Store.sleepGoal = (sleep + 1).coerceAtMost(12) })
            Goal("Heart rate", "Maximum heart rate", max.toString(), "bpm", Fit.Lime, "Sets the heart rate zones. A common estimate is 220 minus your age.",
                onLess = { Store.maxHeartRate = (max - 1).coerceAtLeast(120); Widgets.refresh() },
                onMore = { Store.maxHeartRate = (max + 1).coerceAtMost(220); Widgets.refresh() })
            AppCard(padding = 18) {
                Text("Zones at ${max} bpm", style = MaterialTheme.typography.titleMedium)
                Zone.entries.forEachIndexed { i, zone ->
                    val from = Math.round(zone.low * max).toInt()
                    val to = Zone.entries.getOrNull(i + 1)?.let { Math.round(it.low * max).toInt() - 1 }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(zone.label, style = MaterialTheme.typography.bodyMedium, color = zoneColor(zone))
                        Text(if (to == null) "$from+ bpm" else "$from–$to bpm", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                    }
                }
            }
        }
    }
}

fun zoneColor(zone: Zone): Color = when (zone) {
    Zone.Rest -> Color(0xFF8E8E93)
    Zone.Light -> Fit.Blue
    Zone.Cardio -> Fit.Green
    Zone.Hard -> Color(0xFFFFB020)
    Zone.Peak -> Fit.Red
}

@Composable
private fun Goal(group: String, title: String, value: String, unit: String, color: Color, note: String, onLess: () -> Unit, onMore: () -> Unit) {
    AppCard(padding = 18) {
        Text(group.uppercase(), style = MaterialTheme.typography.labelMedium, color = color)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            FilledTonalIconButton(onClick = onLess) { Icon(Icons.Rounded.Remove, contentDescription = "Lower") }
            BigNumber(value, unit, color, size = 36)
            FilledTonalIconButton(onClick = onMore) { Icon(Icons.Rounded.Add, contentDescription = "Raise") }
        }
        Text(note, style = MaterialTheme.typography.labelMedium, color = Fit.Label, modifier = Modifier.padding(top = 8.dp))
    }
}
