package site.shoyabsiddique.wristplanner.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import site.shoyabsiddique.wristplanner.assistant.Ai
import site.shoyabsiddique.wristplanner.assistant.KEEP_ALWAYS
import site.shoyabsiddique.wristplanner.assistant.KEEP_A_WHILE
import site.shoyabsiddique.wristplanner.assistant.KEEP_NEVER
import site.shoyabsiddique.wristplanner.assistant.MODELS
import site.shoyabsiddique.wristplanner.assistant.Model
import site.shoyabsiddique.wristplanner.assistant.ModelState
import site.shoyabsiddique.wristplanner.assistant.Models
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.SectionTitle
import site.shoyabsiddique.wristplanner.ui.SwitchRow
import site.shoyabsiddique.wristplanner.ui.theme.Fit

private val KEEP = listOf(
    Triple(KEEP_NEVER, "Only when asked", "Frees memory at once. The first answer takes longest."),
    Triple(KEEP_A_WHILE, "For 10 minutes after use", "Follow-up questions are quick, then the memory is freed."),
    Triple(KEEP_ALWAYS, "Always", "Quickest. Holds well over 1 GB of memory, and Android may still close it."),
)

/** Which model answers what the assistant cannot, and how long it stays in memory. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var changes by remember { mutableIntStateOf(0) }
    val on = remember(changes) { Ai.isOn(context) }
    val model = remember(changes) { Ai.model(context) }
    val keep = remember(changes) { Ai.keep(context) }
    val hasKey = remember(changes) { Ai.hasKey(context) }
    val states = remember(changes) { MODELS.associate { it.id to Models.state(context, it) } }
    var importing by remember { mutableStateOf(false) }
    var addingKey by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("Why is the sky blue?") }
    var answer by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }

    // A download moves on by itself, so look again while one is running.
    LaunchedEffect(states) {
        if (states.values.any { it is ModelState.Downloading }) {
            delay(1_000)
            changes++
        }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importing = true
            val problem = withContext(Dispatchers.IO) { runCatching { Models.import(context, uri) }.exceptionOrNull() }
            importing = false
            if (problem != null) Toast.makeText(context, problem.message ?: "The file could not be imported", Toast.LENGTH_LONG).show()
            else Ai.setModel(context, MODELS.first { it.id == "imported" })
            changes++
        }
    }

    fun action(item: Model): Pair<String, () -> Unit>? {
        val state = states.getValue(item.id)
        return when {
            item.file == null -> if (hasKey) "Remove key" to { Ai.setKey(context, null); changes++ } else "Add key" to { addingKey = true }
            state is ModelState.Downloading -> "Cancel" to { Models.remove(context, item); changes++ }
            state == ModelState.Ready -> "Delete" to { Models.remove(context, item); changes++ }
            item.url != null -> "Download" to { Models.download(context, item); changes++ }
            else -> null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI answers") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppCard {
                SwitchRow(
                    title = "Answer other questions with AI", checked = on, onChange = { Ai.setOn(context, it); changes++ },
                    detail = "Used when the assistant has no answer of its own", icon = Icons.Rounded.AutoAwesome,
                )
            }

            SectionTitle("Model", Modifier.padding(top = 8.dp))
            AppCard(shape = MaterialTheme.shapes.large) {
                MODELS.forEach { item ->
                    val detail = when (val state = states.getValue(item.id)) {
                        is ModelState.Downloading ->
                            state.percent?.let { "Downloading, $it%" } ?: "Waiting for Wi-Fi"
                        ModelState.Ready -> "Ready · ${item.detail}"
                        ModelState.Missing -> if (item.file == null && hasKey) "Key saved · ${item.detail}" else item.detail
                    }
                    Choice(item.name, detail, model.id == item.id, { Ai.setModel(context, item); changes++ }, action(item))
                }
                TextButton(onClick = { pickFile.launch(arrayOf("*/*")) }, enabled = !importing) {
                    Text(if (importing) "Importing…" else "Import a model file")
                }
            }

            SectionTitle("Keep the model ready", Modifier.padding(top = 8.dp))
            AppCard(shape = MaterialTheme.shapes.large) {
                KEEP.forEach { (value, title, detail) ->
                    Choice(title, detail, keep == value, { Ai.setKeep(context, value); changes++ })
                }
            }

            SectionTitle("Try the model", Modifier.padding(top = 8.dp))
            AppCard(shape = MaterialTheme.shapes.large) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(question, { question = it }, label = { Text("Question") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            scope.launch {
                                asking = true
                                answer = null
                                val from = System.currentTimeMillis()
                                val reply = Ai.ask(context, question)
                                answer = "$reply\n\nTook ${(System.currentTimeMillis() - from + 500) / 1000} seconds."
                                asking = false
                            }
                        },
                        enabled = !asking && question.isNotBlank() && Ai.ready(context),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (asking) "Thinking…" else "Ask") }
                    answer?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }

            Text(
                "Models on the phone keep your questions on the phone. Gemini online sends the question to Google. " +
                    "Your health readings and meetings are not given to any model. Models can be wrong.",
                style = MaterialTheme.typography.labelMedium,
                color = Fit.Label,
            )
        }
    }

    if (addingKey) {
        var key by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addingKey = false },
            title = { Text("Gemini API key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Create one at aistudio.google.com. It is stored encrypted on this phone. On the free tier Google may use what you send to improve its products.")
                    OutlinedTextField(key, { key = it }, label = { Text("Key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(onClick = { Ai.setKey(context, key); addingKey = false; changes++ }, enabled = key.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { addingKey = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Choice(title: String, detail: String, selected: Boolean, onSelect: () -> Unit, action: Pair<String, () -> Unit>? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
        }
        if (action != null) TextButton(onClick = action.second) { Text(action.first) }
    }
}
