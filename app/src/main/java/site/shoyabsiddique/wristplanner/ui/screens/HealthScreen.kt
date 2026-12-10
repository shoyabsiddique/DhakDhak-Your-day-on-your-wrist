package site.shoyabsiddique.wristplanner.ui.screens

import site.shoyabsiddique.wristplanner.ui.theme.Fit
import site.shoyabsiddique.wristplanner.ui.BigNumber
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import site.shoyabsiddique.wristplanner.report.storedReport
import site.shoyabsiddique.wristplanner.report.writePdf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.hrv.Hrv
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.IconBubble
import site.shoyabsiddique.wristplanner.ui.stamp
import site.shoyabsiddique.wristplanner.watch.Watch
import java.time.LocalDate

@Composable
fun HealthScreen(connected: Boolean, onMeasureHrv: () -> Unit, onWeeklyReport: () -> Unit, onGoals: () -> Unit = {}, onSleep: () -> Unit = {}, onDaily: (DailyPage) -> Unit = {}, scroll: ScrollState = rememberScrollState(), onRecords: (RecordPage) -> Unit = {}) {
    val context = LocalContext.current
    var exported by remember { mutableStateOf<String?>(null) }
    // The system file picker: the user chooses where the PDF goes.
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            exported = try {
                context.contentResolver.openOutputStream(uri)!!.use { writePdf(storedReport(30), it) }
                "PDF saved with the last 30 days."
            } catch (e: Exception) {
                "The PDF could not be saved."
            }
        }
    }
    var range by rememberSaveable { mutableIntStateOf(0) }
    val ranges = listOf("Day" to 1L, "Week" to 7L, "Month" to 30L)
    val revision by Store.revision.collectAsState()
    val measuring by Watch.measuring.collectAsState()
    val problem by Watch.problem.collectAsState()
    val since = LocalDate.now().minusDays(ranges[range].second - 1).atStartOfDay().millis()
    val heart = remember(revision, since) { Store.samples(Metric.HeartRate, since) }
    val oxygen = remember(revision, since) { Store.samples(Metric.SpO2, since) }
    val variability = remember(revision, since) { Store.samples(Metric.Hrv, since) }
    // Compared against a month of readings, whatever range is on screen.
    val comparison = remember(revision) {
        val month = Store.samples(Metric.Hrv, LocalDate.now().minusDays(29).atStartOfDay().millis()).map { it.value }
        month.lastOrNull()?.let { Hrv.compare(it, month.dropLast(1)) }
    }
    // The watch reports a running total, so each day counts once, at its highest.
    val steps = remember(revision, since) {
        Store.samples(Metric.Steps, since)
            .groupBy { localTime(it.at).toLocalDate() }
            .map { (_, day) -> day.maxBy { it.value } }
    }
    val colors = MaterialTheme.colorScheme

    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ranges.forEachIndexed { index, (label, _) ->
                SegmentedButton(
                    selected = range == index,
                    onClick = { range = index },
                    shape = SegmentedButtonDefaults.itemShape(index, ranges.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = Color(0xFF3A3A3C),
                        activeContentColor = Color.White,
                        inactiveContainerColor = Color(0xFF1C1C1E),
                        inactiveContentColor = Color(0xFF8E8E93),
                        activeBorderColor = Color.Transparent,
                        inactiveBorderColor = Color.Transparent,
                    ),
                    icon = {},
                ) { Text(label) }
            }
        }
        if (measuring != null) {
            Text(
                "Keep still. This takes about a minute, and reminders wait until it finishes.",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        problem?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium) }
        Reading("Heart rate", Metric.HeartRate, "bpm", heart, measuring, connected)
        Text(
            "Includes the readings your watch takes by itself.",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        ZonesCard(revision, onGoals)
        SleepCard(revision, onSleep)
        Reading("SpO2", Metric.SpO2, "%", oxygen, measuring, connected)
        AppCard {
            val latest = variability.lastOrNull()
            MetricHeader("Heart rate variability", latest?.value?.toString() ?: "–", latest?.let { stamp(it.at) } ?: "No data", unit = "ms", color = Fit.Green) {
                FilledTonalButton(onClick = onMeasureHrv) { Text("Measure") }
            }
            if (variability.size > 1) {
                LineChart(variability.map { it.value.toFloat() }, Fit.Green)
                Spacer(Modifier.height(8.dp))
            }
            Text(
                comparison ?: "Uses your phone camera and flash for about a minute.",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        AppCard {
            val latest = steps.lastOrNull()
            MetricHeader("Steps", latest?.let { "%,d".format(it.value) } ?: "–", latest?.let { stamp(it.at) } ?: "No data", color = Fit.Lavender) {
                IconBubble(Icons.AutoMirrored.Rounded.DirectionsWalk)
            }
            if (steps.size > 1) BarChart(steps.map { it.value.toFloat() })
        }
        DailyTiles(onDaily)
        RecordTiles(onRecords)
        // Sleep is left out: the watch has not returned any sleep records.
        ReportRow(Icons.Rounded.Summarize, "Weekly report", onWeeklyReport)
        ReportRow(Icons.Rounded.Summarize, "Goals and heart zones", onGoals)
        ReportRow(Icons.Rounded.PictureAsPdf, "Export for doctor (PDF)") {
            export.launch("health-${LocalDate.now()}.pdf")
        }
        exported?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Reading(title: String, metric: Metric, unit: String, samples: List<Sample>, measuring: Metric?, connected: Boolean) {
    val latest = samples.lastOrNull()
    val suffix = if (unit == "%") unit else " $unit"
    val tone = if (metric == Metric.HeartRate) Fit.Red else Fit.Blue
    AppCard {
        MetricHeader(title, latest?.value?.toString() ?: "–", latest?.let { stamp(it.at) } ?: "No data", unit = unit, color = tone) {
            FilledTonalButton(onClick = { Watch.measure(metric) }, enabled = connected && measuring == null) {
                Text(if (measuring == metric) "Measuring…" else "Measure now")
            }
        }
        if (samples.size > 1) {
            LineChart(samples.map { it.value.toFloat() }, tone)
            Spacer(Modifier.height(8.dp))
            Text(
                "Range ${samples.minOf { it.value }}–${samples.maxOf { it.value }}$suffix · ${samples.size} readings",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MetricHeader(title: String, value: String, note: String, unit: String = "", color: Color = Fit.Lime, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BigNumber(value, unit, color, size = 34)
            Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun LineChart(values: List<Float>, color: Color) {
    Canvas(Modifier.fillMaxWidth().height(80.dp)) {
        val min = values.min()
        val span = (values.max() - min).coerceAtLeast(1f)
        val step = size.width / (values.size - 1)
        val inset = 6.dp.toPx()
        fun point(i: Int) = Offset(i * step, size.height - inset - (values[i] - min) / span * (size.height - 2 * inset))
        val path = Path().apply {
            moveTo(point(0).x, point(0).y)
            for (i in 1 until values.size) lineTo(point(i).x, point(i).y)
        }
        drawPath(path, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, radius = 4.dp.toPx(), center = point(values.lastIndex))
    }
}

@Composable
private fun BarChart(values: List<Float>) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(80.dp)) {
        val max = values.max().coerceAtLeast(1f)
        val slot = size.width / values.size
        values.forEachIndexed { i, value ->
            val height = value / max * size.height
            drawRoundRect(
                color,
                topLeft = Offset(i * slot + slot * 0.2f, size.height - height),
                size = Size(slot * 0.6f, height),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
        }
    }
}

@Composable
private fun ReportRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AppCard(shape = MaterialTheme.shapes.large, modifier = Modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = colors.primary)
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}
