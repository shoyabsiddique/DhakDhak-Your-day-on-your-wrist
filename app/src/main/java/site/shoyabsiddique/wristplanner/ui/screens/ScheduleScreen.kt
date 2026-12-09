package site.shoyabsiddique.wristplanner.ui.screens

import site.shoyabsiddique.wristplanner.ui.theme.Fit
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.Kind
import site.shoyabsiddique.wristplanner.reminders.Reminder
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.ui.icon
import site.shoyabsiddique.wristplanner.ui.IconBubble
import site.shoyabsiddique.wristplanner.ui.SwitchRow

@Composable
fun ScheduleScreen(onAdd: () -> Unit, onEdit: (Long) -> Unit) {
    val context = LocalContext.current
    val revision by Store.revision.collectAsState()
    val all = remember(revision) { Store.reminders() }
    val quietHours = remember(revision) { Store.quietHours }
    var kind by rememberSaveable { mutableStateOf<Kind?>(null) }
    val shown = all.filter { kind == null || it.kind == kind }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Reminders", style = MaterialTheme.typography.titleLarge)
                FilledTonalButton(onClick = onAdd) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Add")
                }
            }
        }
        item {
            AppCard {
                SwitchRow(
                    title = "Quiet hours",
                    detail = "22:30 – 07:00 · Mute non-urgent buzz",
                    icon = Icons.Rounded.Bedtime,
                    checked = quietHours,
                    onChange = { Store.quietHours = it },
                )
            }
        }
        item {
            // Scrolls sideways so the last chip never wraps onto a second line.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = kind == null, onClick = { kind = null }, colors = FilterChipDefaults.filterChipColors(
                        containerColor = Fit.Card, labelColor = Color.White,
                        selectedContainerColor = Fit.Lime, selectedLabelColor = Color.Black,
                    ), border = null, shape = CircleShape, label = { Text("All") })
                Kind.entries.forEach {
                    FilterChip(selected = kind == it, onClick = { kind = it }, colors = FilterChipDefaults.filterChipColors(
                        containerColor = Fit.Card, labelColor = Color.White,
                        selectedContainerColor = Fit.Lime, selectedLabelColor = Color.Black,
                    ), border = null, shape = CircleShape, label = { Text(it.plural) })
                }
            }
        }
        if (all.isEmpty()) {
            item {
                EmptySchedule(onAddSuggested = {
                    Store.save(Reminder(title = "Drink water", start = 9 * 60, end = 18 * 60, everyMinutes = 120, kind = Kind.Habit))
                    Scheduler.edited(context)
                })
            }
        } else if (shown.isEmpty()) {
            item { Text("Nothing in this group yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(shown, key = { it.id }) { reminder ->
                AppCard(shape = MaterialTheme.shapes.large, modifier = Modifier.clickable { onEdit(reminder.id) }) {
                    SwitchRow(
                        title = reminder.title,
                        detail = "${reminder.timeText()} · ${reminder.repeatText()}",
                        icon = reminder.icon(),
                        urgent = reminder.urgent,
                        checked = reminder.enabled,
                        onChange = {
                            Store.save(reminder.copy(enabled = it))
                            Scheduler.edited(context)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptySchedule(onAddSuggested: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AppCard(padding = 24) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconBubble(Icons.Rounded.EventAvailable)
            Spacer(Modifier.height(12.dp))
            Text("Nothing scheduled yet", style = MaterialTheme.typography.titleLarge)
            Text(
                "Start with one simple reminder. It stays backed up on your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(16.dp))
        AppCard(color = colors.surfaceContainerHigh, shape = MaterialTheme.shapes.large) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Suggested first reminder", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text("Drink water", style = MaterialTheme.typography.titleMedium)
            Text("09:00 – 18:00 · Every 2 hours", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onAddSuggested, modifier = Modifier.fillMaxWidth()) { Text("Add this reminder") }
        }
    }
}
