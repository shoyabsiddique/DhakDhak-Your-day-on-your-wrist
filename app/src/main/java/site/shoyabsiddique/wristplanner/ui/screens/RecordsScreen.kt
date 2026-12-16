package site.shoyabsiddique.wristplanner.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import site.shoyabsiddique.wristplanner.data.Backup
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.HealthRecord
import site.shoyabsiddique.wristplanner.health.LabResult
import site.shoyabsiddique.wristplanner.health.LabState
import site.shoyabsiddique.wristplanner.health.Labs
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class RecordPage(val title: String) { Labs("Lab results"), Age("Biological age"), Records("Health records"), Backup("Backup"), Body("Fitness and lifestyle age") }

private val fullDay = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun number(value: Double) = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

private fun stateColor(state: LabState) = when (state) {
    LabState.Within -> Fit.Green
    LabState.Unknown -> Fit.Lime
    else -> StrainOrange
}

private fun biologicalAge(): Double? {
    val birth = Store.birthYear ?: return null
    val latest = Labs.latest(Store.labs())
    // The age the person was when the newest of these results was taken.
    val taken = Labs.ageMarkers.mapNotNull { latest[it.name]?.date }.maxOrNull() ?: return null
    return Labs.biologicalAge(latest.mapValues { it.value.value }, taken.year - birth)
}

/** Four tiles on the Health tab: results, biological age, documents and backup. */
@Composable
fun RecordTiles(onOpen: (RecordPage) -> Unit) {
    val revision by Store.revision.collectAsState()
    val results = remember(revision) { Labs.latest(Store.labs()) }
    val age = remember(revision) { biologicalAge() }
    val documents = remember(revision) { Store.healthRecords().size }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val outside = results.values.count { Labs.state(it.marker, it.value).let { s -> s == LabState.Below || s == LabState.Above } }
            Tile(
                "Lab results", "Blood tests",
                if (results.isEmpty()) "Add" else if (outside == 0) "${results.size} markers" else "$outside outside",
                if (outside > 0) StrainOrange else Fit.Lime, Modifier.weight(1f),
            ) { onOpen(RecordPage.Labs) }
            Tile("Biological age", "From blood tests", age?.let { "%.1f".format(it) } ?: "Set up", Fit.Green, Modifier.weight(1f)) { onOpen(RecordPage.Age) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Records", "Reports and notes", if (documents == 0) "Add" else "$documents saved", Fit.Blue, Modifier.weight(1f)) { onOpen(RecordPage.Records) }
            Tile("Backup", "Save or restore", "Your data", Fit.Lavender, Modifier.weight(1f)) { onOpen(RecordPage.Backup) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val body = remember(revision) { bodyAges() }
            Tile("Fitness age", "From heart rate", body.fitness?.let { "%.0f".format(it.age) } ?: "Set up", Fit.Green, Modifier.weight(1f)) { onOpen(RecordPage.Body) }
            Tile("Lifestyle age", "Steps, sleep, more", body.lifestyle?.let { "%.0f".format(it.age) } ?: "Set up", Fit.Lime, Modifier.weight(1f)) { onOpen(RecordPage.Body) }
        }
    }
}

@Composable
fun RecordsScreen(page: RecordPage, onBack: () -> Unit) {
    Page(onBack, page.title) {
        when (page) {
            RecordPage.Labs -> LabsPage()
            RecordPage.Age -> AgePage()
            RecordPage.Records -> DocumentsPage()
            RecordPage.Backup -> BackupPage()
            RecordPage.Body -> BodyPage()
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = Fit.Label)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateButton(date: LocalDate, onChange: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    FilledTonalButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Date: " + if (date == LocalDate.now()) "today" else date.format(fullDay))
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text("Choose") }
            },
        ) { DatePicker(state) }
    }
}

@Composable
private fun LabsPage() {
    val revision by Store.revision.collectAsState()
    val results = remember(revision) { Store.labs() }
    var adding by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<String?>(null) }

    if (adding) {
        LabForm(onDone = { adding = false })
        return
    }
    Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Add a result") }
    val latest = Labs.latest(results)
    if (latest.isEmpty()) {
        AppCard(padding = 18) { Text("Type in the values from a blood report to follow them over time.", color = Fit.Label) }
    }
    latest.values.sortedByDescending { it.date }.forEach { result ->
        val state = Labs.state(result.marker, result.value)
        AppCard(modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).clickable { shown = if (shown == result.marker) null else result.marker }, padding = 18) {
            Text(result.marker, style = MaterialTheme.typography.titleMedium)
            Note(result.date.format(fullDay))
            BigNumber(number(result.value), "", stateColor(state), size = 28)
            Note(listOf(result.unit, state.label).filter { it.isNotEmpty() }.joinToString(" · "))
            if (shown == result.marker) {
                Labs.markers.firstOrNull { it.name == result.marker }?.let {
                    Note("Typical range " + (if (it.low == null) "under ${number(it.high!!)}" else if (it.high == null) "over ${number(it.low)}" else "${number(it.low)} to ${number(it.high)}"))
                }
                results.filter { it.marker == result.marker }.sortedByDescending { it.date }.forEach { past ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(past.date.format(fullDay), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Fit.Label)
                        Text("${number(past.value)} ${past.unit}", style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { Store.deleteLab(past.id) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove ${past.marker} of ${past.date.format(fullDay)}", tint = Fit.Label, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
    Note("Ranges are typical for adults. Your laboratory's range and your doctor come first.")
}

@Composable
private fun LabForm(onDone: () -> Unit) {
    var marker by remember { mutableStateOf(Labs.markers.first()) }
    var own by remember { mutableStateOf("") }
    var ownUnit by remember { mutableStateOf("") }
    var other by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    val typed = value.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }

    AppCard(padding = 18) {
        Text("Which marker?", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (Labs.markers.map { it.name } + "Other").forEach { name ->
                val on = if (name == "Other") other else !other && marker.name == name
                Text(
                    name,
                    Modifier.clip(CircleShape).background(if (on) Fit.Lime else Fit.Raised).clickable {
                        other = name == "Other"
                        Labs.markers.firstOrNull { it.name == name }?.let { marker = it }
                    }.padding(horizontal = 14.dp, vertical = 9.dp),
                    color = if (on) Color.Black else Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (other) {
        OutlinedTextField(own, { own = it }, label = { Text("Marker name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(ownUnit, { ownUnit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    }
    OutlinedTextField(
        value, { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text(if (other) "Value" else "${marker.name} in ${marker.unit}") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
    if (!other && typed != null && Labs.looksLikeAnotherUnit(marker.name, typed)) {
        Text("That is far from the usual numbers. Check the report is in ${marker.unit}.", style = MaterialTheme.typography.bodyMedium, color = StrainOrange)
    }
    DateButton(date) { date = it }
    Button(
        onClick = {
            Store.addLab(LabResult(System.currentTimeMillis(), if (other) own.trim() else marker.name, if (other) ownUnit.trim() else marker.unit, typed!!, date))
            onDone()
        },
        enabled = typed != null && (!other || own.isNotBlank()),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) { Text("Save result") }
    TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
}

@Composable
private fun AgePage() {
    val revision by Store.revision.collectAsState()
    val latest = remember(revision) { Labs.latest(Store.labs()) }
    val birth = remember(revision) { Store.birthYear }
    var year by remember { mutableStateOf(birth?.toString() ?: "") }
    val age = remember(revision) { biologicalAge() }

    if (age != null && birth != null) {
        val calendar = LocalDate.now().year - birth
        AppCard(padding = 18) {
            Text("Biological age", style = MaterialTheme.typography.labelLarge)
            BigNumber("%.1f".format(age), "years", Fit.Green, size = 48)
            Note("Your calendar age is about $calendar")
        }
    }
    AppCard(padding = 18) {
        Text("Year you were born", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            year,
            {
                year = it.filter(Char::isDigit).take(4)
                year.toIntOrNull()?.takeIf { y -> y in 1900..LocalDate.now().year - 15 }?.let { y -> Store.birthYear = y }
            },
            singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Like 1995") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
    AppCard(padding = 18) {
        val have = Labs.ageMarkers.count { latest[it.name] != null }
        Text("Blood results needed", style = MaterialTheme.typography.titleMedium)
        Note("$have of ${Labs.ageMarkers.size} added. Add them under Lab results.")
        Labs.ageMarkers.forEach { marker ->
            val result = latest[marker.name]
            val wrong = result != null && Labs.looksLikeAnotherUnit(marker.name, result.value)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(marker.name, style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (result == null) "Missing" else if (wrong) "Check unit" else "${number(result.value)} ${marker.unit}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (result == null) Fit.Label else if (wrong) StrainOrange else Fit.Lime,
                )
            }
        }
    }
    Note(
        "This is Phenotypic Age (Levine, 2018), worked out from blood results, not from the watch. " +
            "A cold or recent exercise can move it by years. It is not a diagnosis.",
    )
}

private fun fileName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "file"

private fun open(context: Context, file: File): Boolean {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    return try {
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

@Composable
private fun DocumentsPage() {
    val context = LocalContext.current
    val revision by Store.revision.collectAsState()
    val records = remember(revision) { Store.healthRecords().sortedByDescending { it.date } }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var picked by remember { mutableStateOf<Uri?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<Long?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            picked = uri
            if (title.isBlank()) title = fileName(context, uri).substringBeforeLast('.')
        }
    }

    records.forEach { record ->
        AppCard(padding = 18) {
            Text(record.title, style = MaterialTheme.typography.titleMedium)
            Note(record.date.format(fullDay))
            if (record.note.isNotEmpty()) Text(record.note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                record.file?.let { name ->
                    FilledTonalButton(onClick = {
                        if (!open(context, File(Backup.records(context), name))) problem = "No app on this phone can open that file."
                    }) { Text("Open file") }
                }
                TextButton(onClick = {
                    if (removing == record.id) {
                        record.file?.let { File(Backup.records(context), it).delete() }
                        Store.deleteRecord(record.id)
                    } else removing = record.id
                }) { Text(if (removing == record.id) "Tap again to delete" else "Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    AppCard(padding = 18) {
        Text("Add a record", style = MaterialTheme.typography.titleMedium)
        Note("A report, a prescription, an allergy or a note")
        OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp))
        DateButton(date) { date = it }
        FilledTonalButton(onClick = { pick.launch(arrayOf("application/pdf", "image/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text(picked?.let { fileName(context, it) } ?: "Attach a PDF or photo")
        }
        Button(
            onClick = {
                val id = System.currentTimeMillis()
                try {
                    val file = picked?.let { uri ->
                        val name = "$id-" + fileName(context, uri).replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(60)
                        context.contentResolver.openInputStream(uri)!!.use { input ->
                            File(Backup.records(context), name).outputStream().use { input.copyTo(it) }
                        }
                        name
                    }
                    Store.addRecord(HealthRecord(id, title.trim(), note.trim(), date, file))
                    title = ""
                    note = ""
                    picked = null
                    problem = null
                } catch (e: Exception) {
                    problem = "The file could not be copied."
                }
            },
            enabled = title.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) { Text("Save record") }
    }
    problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    Note("Files are copied into the app and stay on this phone. Removing the app removes them, so keep a backup.")
}

@Composable
private fun BackupPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var chosen by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun run(done: String, failed: String, work: () -> Unit) {
        busy = true
        message = null
        scope.launch {
            message = withContext(Dispatchers.IO) {
                try {
                    work()
                    done
                } catch (e: Exception) {
                    failed
                }
            }
            busy = false
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) run("Backup saved.", "The backup could not be saved.") { Backup.write(context, uri) }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> chosen = uri }

    AppCard(padding = 18) {
        Text("Back up", style = MaterialTheme.typography.titleMedium)
        Note("One file with your readings, reminders, workouts, journal, results, records and settings. It is not encrypted, so keep it somewhere private.")
        Button(
            onClick = { save.launch("dhakdhak-backup-${LocalDate.now()}.zip") }, enabled = !busy,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) { Text("Save a backup") }
    }
    AppCard(padding = 18) {
        Text("Restore", style = MaterialTheme.typography.titleMedium)
        Note("Replaces everything now in the app with what is in the backup.")
        FilledTonalButton(onClick = { load.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text("Choose a backup file")
        }
        chosen?.let { uri ->
            Text(fileName(context, uri), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            Button(
                onClick = {
                    chosen = null
                    run("Restored.", "That file is not a DhakDhak backup. Nothing was changed.") {
                        Backup.restore(context, uri)
                        Scheduler.edited(context)
                    }
                },
                enabled = !busy, modifier = Modifier.fillMaxWidth(),
            ) { Text("Replace my data with this") }
        }
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Fit.Lime) }
}
