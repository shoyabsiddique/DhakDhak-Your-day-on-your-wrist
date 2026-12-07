package site.shoyabsiddique.wristplanner.ui.screens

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.report.storedReport
import site.shoyabsiddique.wristplanner.ui.AppCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val DAY = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)

/** The last seven days beside the seven before them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyReportScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsState()
    val now = remember(revision) { storedReport(7) }
    val before = remember(revision) { storedReport(7, LocalDate.now().minusDays(7)) }
    val marks = remember(revision) {
        val since = now.from.atStartOfDay().millis()
        Store.marks(since).filter { it.at >= since }.groupingBy { it.status }.eachCount()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Weekly report") },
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
            Text(
                "${now.from.format(DATE)} – ${now.to.format(DATE)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Figure(
                "Average heart rate",
                now.heart?.let { "${it.average} bpm" },
                now.heart?.let { "Range ${it.low}–${it.high} · ${it.count} readings" },
                change(now.heart?.average, before.heart?.average, "bpm"),
            )
            Figure(
                "Average SpO2",
                now.oxygen?.let { "${it.average}%" },
                now.oxygen?.let { "Lowest ${it.low}% · ${it.count} readings" },
                change(now.oxygen?.average, before.oxygen?.average, "points"),
            )
            Figure(
                "Steps a day",
                now.steps?.let { "%,d".format(it) },
                now.bestSteps?.let { "Best: ${it.date.format(DAY)} with ${"%,d".format(it.steps)}" },
                change(now.steps, before.steps, "steps"),
            )
            Figure(
                "Heart rate variability",
                now.hrv?.let { "${it.average} ms" },
                now.hrv?.let { "${it.count} readings" },
                change(now.hrv?.average, before.hrv?.average, "ms"),
            )
            val done = marks["done"] ?: 0
            val skipped = marks["skip"] ?: 0
            Figure(
                "Reminders",
                "$done done",
                "$skipped skipped. Only those you marked in the app are counted.",
                null,
            )
        }
    }
}

private fun change(now: Int?, before: Int?, unit: String): String? = when {
    now == null || before == null -> null
    now == before -> "Same as the week before"
    else -> "${if (now > before) "Up" else "Down"} ${"%,d".format(abs(now - before))} $unit on the week before"
}

@Composable
private fun Figure(title: String, value: String?, detail: String?, change: String?) {
    val colors = MaterialTheme.colorScheme
    AppCard(shape = MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        }
        Text(value ?: "No data", style = MaterialTheme.typography.headlineMedium)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        if (change != null) Text(change, style = MaterialTheme.typography.labelMedium, color = colors.primary)
    }
}
