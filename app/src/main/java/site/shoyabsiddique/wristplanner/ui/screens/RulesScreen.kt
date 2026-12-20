package site.shoyabsiddique.wristplanner.ui.screens

import site.shoyabsiddique.wristplanner.ui.theme.Fit
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChipDefaults
import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.rules.CustomRule
import site.shoyabsiddique.wristplanner.rules.CustomRules
import site.shoyabsiddique.wristplanner.rules.NotificationWatcher
import site.shoyabsiddique.wristplanner.rules.Rule
import site.shoyabsiddique.wristplanner.rules.Rules
import site.shoyabsiddique.wristplanner.rules.Trigger
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.SectionTitle
import site.shoyabsiddique.wristplanner.ui.SwitchRow

private fun Trigger.icon(): ImageVector = when (this) {
    Trigger.BatteryLow -> Icons.Rounded.BatteryAlert
    Trigger.Disconnected -> Icons.Rounded.BluetoothDisabled
    Trigger.Reconnected -> Icons.Rounded.BluetoothConnected
    Trigger.PhoneAlarm -> Icons.Rounded.Alarm
    Trigger.VipMessage -> Icons.AutoMirrored.Rounded.Message
    Trigger.OneTimeCode -> Icons.Rounded.Password
    Trigger.Sitting -> Icons.AutoMirrored.Rounded.DirectionsWalk
    Trigger.MeetingEnded -> Icons.Rounded.Event
    Trigger.MeetingSoon -> Icons.Rounded.Event
    Trigger.MorningAgenda -> Icons.Rounded.Event
    Trigger.NextMeeting -> Icons.Rounded.Event
    Trigger.IncomingCall -> Icons.Rounded.Call
}

private val SuggestedChips = listOf(
    Trigger.VipMessage to "VIP messages",
    Trigger.OneTimeCode to "One-time codes",
    Trigger.Sitting to "Sitting nudge",
    Trigger.MeetingEnded to "Heart check after meetings",
    Trigger.MeetingSoon to "Meeting heads-up",
    Trigger.MorningAgenda to "Morning agenda",
    Trigger.NextMeeting to "Next meeting warning",
    Trigger.IncomingCall to "Incoming calls",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesScreen() {
    val context = LocalContext.current
    val revision by Store.revision.collectAsState()
    val rules = remember(revision) { Rules.all() }
    var trigger by rememberSaveable { mutableStateOf(Trigger.BatteryLow) }
    var action by rememberSaveable { mutableStateOf(Trigger.BatteryLow.actions.first()) }
    var value by rememberSaveable { mutableStateOf(Trigger.BatteryLow.initial) }

    // The tapped rule, which offers deleting.
    var selected by rememberSaveable { mutableStateOf<Trigger?>(null) }

    // Access is granted on system screens, so it is read again each time we come back.
    var returns by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val lifecycle = (context as ComponentActivity).lifecycle
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) returns++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val notifications = remember(returns) { NotificationWatcher.allowed(context) }
    var explain by remember { mutableStateOf(false) }
    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("Notification access") },
            text = {
                Text(
                    "For this rule, DhakDhak reads incoming notifications to find one-time codes, " +
                        "messages from the people you name, callers and your alarm. A match is sent to your watch. " +
                        "Notification text is not saved on the phone or sent anywhere else.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explain = false
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { explain = false }) { Text("Not now") } },
        )
    }
    var calendar by remember(returns) { mutableStateOf(Rules.mayReadCalendar(context)) }
    val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        calendar = it
        Rules.plan()
    }

    fun edit(rule: Rule) {
        trigger = rule.trigger
        action = rule.action
        value = rule.value
    }

    // The custom rule being edited, which takes over the page.
    var custom by remember { mutableStateOf<CustomRule?>(null) }
    custom?.let { open ->
        CustomRuleEditor(open) {
            if (CustomRules.all().none { it.id == open.id }) CustomRules.remove(open.id)
            custom = null
        }
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (rules.isEmpty()) Text("No rules yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        rules.forEach { rule ->
            AppCard(shape = MaterialTheme.shapes.large, modifier = Modifier.clickable { edit(rule); selected = rule.trigger }) {
                SwitchRow(
                    title = rule.sentence(),
                    icon = rule.trigger.icon(),
                    checked = rule.enabled,
                    onChange = { Rules.put(rule.copy(enabled = it)) },
                )
                if (rule.enabled && rule.trigger.needsNotificationAccess && !notifications) {
                    TextButton(onClick = { explain = true }) {
                        Text("Needs notification access · Allow")
                    }
                }
                if (rule.enabled && rule.trigger.needsCalendar && !calendar) {
                    TextButton(onClick = { askCalendar.launch(Manifest.permission.READ_CALENDAR) }) {
                        Text("Needs calendar access · Allow")
                    }
                }
                if (selected == rule.trigger) {
                    TextButton(onClick = { Rules.remove(rule.trigger) }) {
                        Text("Delete rule", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        val missing = SuggestedChips.filter { (suggested, _) -> rules.none { it.trigger == suggested } }
        if (missing.isNotEmpty()) {
            SectionTitle("Suggested rules", Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                missing.forEach { (suggested, label) ->
                    AssistChip(
                        onClick = {
                            edit(Rule(suggested))
                            // Names are needed first, so that one is only filled into the form below.
                            if (suggested != Trigger.VipMessage) Rules.put(Rule(suggested))
                        },
                        label = { Text(label) },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
            }
        }

        AppCard {
            val existing = rules.find { it.trigger == trigger }
            SectionTitle(if (existing == null) "New rule" else "Change rule")
            Spacer(Modifier.height(12.dp))
            Picker("1 · When", trigger.label, Trigger.entries.map { it.label }) { index ->
                val chosen = Trigger.entries[index]
                edit(rules.find { it.trigger == chosen } ?: Rule(chosen))
            }
            if (trigger == Trigger.VipMessage) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value,
                    { value = it },
                    label = { Text("Names, separated by commas") },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (trigger.options.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    trigger.options.forEach {
                        FilterChip(selected = value == it, onClick = { value = it }, colors = FilterChipDefaults.filterChipColors(containerColor = Fit.Raised, labelColor = Color.White, selectedContainerColor = Fit.Lime, selectedLabelColor = Color.Black), border = null, shape = CircleShape, label = { Text(it + trigger.unit) })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Picker("2 · Do", action.label, trigger.actions.map { it.label }) { action = trigger.actions[it] }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { Rules.put(Rule(trigger, action, value)) },
                enabled = trigger != Trigger.VipMessage || Rule.names(value).isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (existing == null) "Add rule" else "Save rule") }
        }
        CustomRuleList { custom = it }
        Text(
            "Rules run while the watch is connected. Message text and codes go to the watch and are not saved.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun Picker(step: String, selected: String, options: List<String>, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Text(step, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(4.dp))
    Box {
        OutlinedCard(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(selected, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ExpandMore, contentDescription = "Choose")
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(index); open = false })
            }
        }
    }
}
