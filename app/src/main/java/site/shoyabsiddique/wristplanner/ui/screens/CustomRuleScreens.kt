package site.shoyabsiddique.wristplanner.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.rules.Condition
import site.shoyabsiddique.wristplanner.rules.CustomRule
import site.shoyabsiddique.wristplanner.rules.CustomRules
import site.shoyabsiddique.wristplanner.rules.Engine
import site.shoyabsiddique.wristplanner.rules.Rules
import site.shoyabsiddique.wristplanner.rules.Kind
import site.shoyabsiddique.wristplanner.rules.PLACEHOLDERS
import site.shoyabsiddique.wristplanner.rules.READY_MADE
import site.shoyabsiddique.wristplanner.rules.Step
import site.shoyabsiddique.wristplanner.rules.When
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.IconBubble
import site.shoyabsiddique.wristplanner.ui.SectionTitle
import site.shoyabsiddique.wristplanner.ui.SwitchRow
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import kotlinx.coroutines.launch

fun Kind.icon(): ImageVector = when (this) {
    Kind.CallApi -> Icons.Rounded.Language
    Kind.ShowText -> Icons.AutoMirrored.Rounded.Message
    Kind.Ring -> Icons.Rounded.Vibration
    Kind.NotifyPhone -> Icons.Rounded.Notifications
    Kind.Measure -> Icons.Rounded.FavoriteBorder
    Kind.Torch -> Icons.Rounded.FlashlightOn
    Kind.Wait -> Icons.Rounded.Timer
}

/** The list shown under the built-in rules. */
@Composable
fun CustomRuleList(onOpen: (CustomRule) -> Unit) {
    val revision by CustomRules.revision.collectAsState()
    val rules = remember(revision) { CustomRules.all() }
    val remote = remember(revision) { CustomRules.remoteMode }
    SectionTitle("Custom rules", Modifier.padding(top = 8.dp))
    if (rules.any { it.on == When.RemoteNext || it.on == When.RemotePrevious || it.on == When.RemotePlay }) {
        AppCard(shape = MaterialTheme.shapes.large) {
            SwitchRow(
                title = "Remote mode", detail = "Watch music buttons run your rules instead", checked = remote,
                onChange = { CustomRules.remoteMode = it },
            )
        }
    }
    rules.forEach { rule ->
        AppCard(shape = MaterialTheme.shapes.large, modifier = Modifier.clickable { onOpen(rule) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBubble(Icons.Rounded.Bolt)
                Column(Modifier.weight(1f)) {
                    Text(rule.name.ifEmpty { "Unnamed rule" }, style = MaterialTheme.typography.titleMedium)
                    Text(rule.sentence(), style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                }
                Switch(checked = rule.enabled, onCheckedChange = { CustomRules.put(rule.copy(enabled = it)) })
            }
        }
    }
    Button(
        onClick = { onOpen(CustomRule(id = (rules.maxOfOrNull { it.id } ?: 0) + 1)) },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("New custom rule") }
    Text(
        "Custom rules are kept encrypted on this phone and are not part of backups.",
        style = MaterialTheme.typography.labelMedium, color = Fit.Label,
    )
}

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = Color.White)
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label) }, border = null, shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Fit.Raised, labelColor = Color.White, selectedContainerColor = Fit.Lime, selectedLabelColor = Color.Black,
        ),
    )
}

@Composable
private fun StepLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
}

/** The page for one custom rule: when, only if, do, and what happened the last times. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomRuleEditor(initial: CustomRule, onClose: () -> Unit) {
    var rule by remember { mutableStateOf(initial) }
    // The index of the step being edited, or null.
    var editing by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val revision by CustomRules.revision.collectAsState()
    val history = remember(revision) { CustomRules.history(initial.id) }
    var calendar by remember { mutableStateOf(Rules.mayReadCalendar(context)) }
    val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { calendar = it }
    // Kept here, so the page is where it was after a step is closed.
    val page = rememberScrollState()

    val open = editing
    if (open != null) {
        StepEditor(
            rule.steps[open],
            onChange = { step -> rule = rule.copy(steps = rule.steps.toMutableList().also { it[open] = step }) },
            onBack = { editing = null },
        )
        return
    }

    BackHandler(onBack = onClose)
    val saved = remember(revision) { CustomRules.all().any { it.id == initial.id } }
    Column(
        Modifier.fillMaxSize().verticalScroll(page).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(if (saved) "Edit rule" else "New rule", onClose)
        OutlinedTextField(rule.name, { rule = rule.copy(name = it) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        AppCard {
            StepLabel("WHEN")
            Picker("Trigger", rule.on.label, When.entries.map { "${it.group} · ${it.label}" }) { index ->
                val chosen = When.entries[index]
                rule = rule.copy(on = chosen, value = chosen.options.firstOrNull().orEmpty())
            }
            if (rule.on.options.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rule.on.options.forEach { option -> Choice(option + rule.on.unit, rule.value == option) { rule = rule.copy(value = option) } }
                }
            }
            if (rule.on == When.FindPhone) {
                Text("While this rule is on, the button runs it and the phone does not ring.", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            }
        }

        AppCard {
            StepLabel("ONLY IF")
            Text(
                if (rule.conditions.isEmpty()) "Always. Tap to add a condition." else "All of the picked ones must be true.",
                style = MaterialTheme.typography.bodyMedium, color = Fit.Label,
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Condition.entries.forEach { condition ->
                    val on = condition in rule.conditions
                    Choice(condition.label, on) {
                        rule = rule.copy(conditions = if (on) rule.conditions - condition else rule.conditions + condition)
                    }
                }
            }
            if (Condition.NotInMeeting in rule.conditions && !calendar) {
                TextButton(onClick = { askCalendar.launch(Manifest.permission.READ_CALENDAR) }) { Text("Needs calendar access · Allow") }
            }
        }

        AppCard {
            StepLabel("DO")
            if (rule.steps.isEmpty()) Text("No steps yet.", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
            rule.steps.forEachIndexed { index, step ->
                Row(
                    Modifier.fillMaxWidth().clickable { editing = index }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBubble(step.kind.icon())
                    Column(Modifier.weight(1f)) {
                        Text("${index + 1}. ${step.kind.label}", style = MaterialTheme.typography.titleMedium)
                        Text(step.summary(), style = MaterialTheme.typography.bodyMedium, color = Fit.Label, maxLines = 2)
                    }
                    IconButton(onClick = { rule = rule.copy(steps = rule.steps.filterIndexed { i, _ -> i != index }) }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove step", tint = Fit.Label)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Add a step", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kind.entries.forEach { kind ->
                    AssistChip(
                        onClick = { rule = rule.copy(steps = rule.steps + Step(kind)) },
                        label = { Text(kind.label) },
                        leadingIcon = { Icon(kind.icon(), contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
            }
        }

        Button(
            onClick = { scope.launch { CustomRules.run(rule, test = true) } },
            enabled = rule.steps.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = Fit.Raised, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Test now") }
        Button(
            onClick = {
                CustomRules.put(rule)
                onClose()
            },
            enabled = rule.steps.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save rule") }

        AppCard {
            SectionTitle("History")
            if (history.isEmpty()) Text("Each run and what it replied will be listed here.", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
            history.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White, modifier = Modifier.padding(top = 6.dp)) }
        }
        if (saved) {
            TextButton(onClick = { CustomRules.remove(rule.id); onClose() }) {
                Text("Delete rule", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** The settings of one step. Changes apply as they are typed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepEditor(step: Step, onChange: (Step) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val code = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(step.kind.label, onBack)
        when (step.kind) {
            Kind.CallApi -> {
                AppCard {
                    StepLabel("READY MADE")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        READY_MADE.forEach { (name, ready) -> AssistChip(onClick = { onChange(ready) }, label = { Text(name) }) }
                    }
                }
                AppCard {
                    StepLabel("REQUEST")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("GET", "POST", "PUT").forEach { Choice(it, step.method == it) { onChange(step.copy(method = it)) } }
                    }
                    OutlinedTextField(step.url, { onChange(step.copy(url = it)) }, label = { Text("Address") }, textStyle = code, modifier = Modifier.fillMaxWidth())
                    val problem = if (step.url.isBlank()) null else Engine.refused(Engine.fill(step.url, PLACEHOLDERS.associate { it.trim('{', '}') to "0" }))
                    if (problem != null) Text(problem, style = MaterialTheme.typography.labelMedium, color = Fit.Red)
                    OutlinedTextField(
                        step.headers, { onChange(step.copy(headers = it)) }, label = { Text("Headers, one per line") },
                        textStyle = code, minLines = 2, modifier = Modifier.fillMaxWidth(),
                    )
                    if (step.method != "GET") {
                        OutlinedTextField(
                            step.body, { onChange(step.copy(body = it)) }, label = { Text("Body") },
                            textStyle = code, minLines = 3, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (step.method == "GET") "Add a value to the address" else "Add a value to the body",
                        style = MaterialTheme.typography.labelMedium, color = Fit.Label,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (PLACEHOLDERS - "{reply}").forEach { value ->
                            AssistChip(
                                onClick = { onChange(if (step.method == "GET") step.copy(url = step.url + value) else step.copy(body = step.body + value)) },
                                label = { Text(value) },
                            )
                        }
                    }
                }
                AppCard {
                    StepLabel("REPLY")
                    OutlinedTextField(
                        step.replyPath, { onChange(step.copy(replyPath = it)) }, label = { Text("Field to keep, e.g. current.temperature_2m") },
                        textStyle = code, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Later steps can use it as {reply}.", style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                }
                Text(
                    "Keys are stored encrypted and left out of backups. Messages and one-time codes are never available to requests.",
                    style = MaterialTheme.typography.labelMedium, color = Fit.Label,
                )
            }
            Kind.ShowText, Kind.NotifyPhone -> AppCard {
                OutlinedTextField(step.text, { onChange(step.copy(text = it)) }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Add a value", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PLACEHOLDERS.forEach { value -> AssistChip(onClick = { onChange(step.copy(text = step.text + value)) }, label = { Text(value) }) }
                }
            }
            Kind.Wait -> AppCard {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 5, 10, 30).forEach { Choice("$it min", step.minutes == it) { onChange(step.copy(minutes = it)) } }
                }
            }
            else -> AppCard { Text(step.kind.hint + ". Nothing to set up.", style = MaterialTheme.typography.bodyLarge, color = Color.White) }
        }
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
}
