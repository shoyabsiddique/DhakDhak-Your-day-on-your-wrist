package site.shoyabsiddique.wristplanner.ui.screens

import site.shoyabsiddique.wristplanner.ui.theme.Fit
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.EVERY_DAY
import site.shoyabsiddique.wristplanner.reminders.Kind
import site.shoyabsiddique.wristplanner.reminders.Reminder
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.reminders.WEEKDAYS
import site.shoyabsiddique.wristplanner.reminders.WEEKENDS
import site.shoyabsiddique.wristplanner.reminders.parseReminder
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.SwitchRow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private val Repeats = listOf("Once" to 0, "Every day" to EVERY_DAY, "Mon – Fri" to WEEKDAYS, "Sat, Sun" to WEEKENDS)

/** Adds a reminder from a typed sentence, or edits the one with [id] (0 for a new one). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddReminderSheet(id: Long, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val existing = remember(id) { Store.reminders().find { it.id == id } }
    var text by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf(existing?.title) }
    // Choices made by hand win over what the sentence says.
    var pickedTime by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickedDays by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickedUrgent by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: Kind.Reminder) }
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    val parsed = parseReminder(text, LocalDateTime.now())
    var draft = if (text.isBlank()) existing else parsed.reminder
    pickedTime?.let { time ->
        // A picked time replaces any repeating range.
        draft = (draft ?: Reminder(title = "", start = time, days = 0)).copy(start = time, end = time, everyMinutes = 0)
    }
    val result = draft?.let { base ->
        val days = pickedDays ?: base.days
        val today = LocalDate.now()
        val passed = base.start <= LocalTime.now().let { it.hour * 60 + it.minute }
        base.copy(
            id = existing?.id ?: 0,
            title = (title ?: parsed.title).trim(),
            days = days,
            date = if (days != 0) null
            else base.date?.takeIf { it > today || (it == today && !passed) } ?: if (passed) today.plusDays(1) else today,
            urgent = pickedUrgent ?: if (text.isBlank()) base.urgent else parsed.urgent,
            kind = kind,
            enabled = existing?.enabled ?: true,
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (existing == null) "Add reminder" else "Edit reminder", style = MaterialTheme.typography.headlineMedium)
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(if (existing == null) "Describe your reminder" else "Describe a new time") },
                placeholder = { Text("Drink water every 2 hours from 9 to 6") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                shape = MaterialTheme.shapes.medium,
            )
            Text("Check details", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            OutlinedTextField(
                value = title ?: parsed.title,
                onValueChange = { title = it },
                label = { Text("Title") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
            )
            AppCard(shape = MaterialTheme.shapes.large) {
                Detail("Time", result?.timeText() ?: "Tap to set", Modifier.clickable { choosingTime = true })
                Detail("Repeat", result?.repeatText() ?: "–")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Repeats.forEach { (label, days) ->
                        FilterChip(selected = result?.days == days, onClick = { pickedDays = days }, colors = FilterChipDefaults.filterChipColors(containerColor = Fit.Raised, labelColor = Color.White, selectedContainerColor = Fit.Lime, selectedLabelColor = Color.Black), border = null, shape = CircleShape, label = { Text(label) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kind.entries.forEach {
                        FilterChip(selected = kind == it, onClick = { kind = it }, colors = FilterChipDefaults.filterChipColors(containerColor = Fit.Raised, labelColor = Color.White, selectedContainerColor = Fit.Lime, selectedLabelColor = Color.Black), border = null, shape = CircleShape, label = { Text(it.label) })
                    }
                }
                SwitchRow(
                    title = "Urgent",
                    detail = "Also rings the watch",
                    icon = Icons.Rounded.NotificationsActive,
                    urgent = true,
                    checked = result?.urgent ?: pickedUrgent ?: false,
                    onChange = { pickedUrgent = it },
                )
            }
            Button(
                onClick = {
                    if (result != null) {
                        Store.save(result)
                        Scheduler.edited(context)
                        onDismiss()
                    }
                },
                enabled = result != null && result.title.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Save") }
            if (existing != null) {
                TextButton(
                    onClick = {
                        Store.delete(existing.id)
                        Scheduler.edited(context)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Delete reminder", color = colors.error) }
            }
        }
    }

    if (choosingTime) {
        val start = result?.start ?: (9 * 60)
        val picker = rememberTimePickerState(start / 60, start % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { choosingTime = false },
            confirmButton = {
                TextButton(onClick = { pickedTime = picker.hour * 60 + picker.minute; choosingTime = false }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { choosingTime = false }) { Text("Cancel") } },
            text = { TimePicker(picker) },
        )
    }
}

@Composable
private fun Detail(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}
