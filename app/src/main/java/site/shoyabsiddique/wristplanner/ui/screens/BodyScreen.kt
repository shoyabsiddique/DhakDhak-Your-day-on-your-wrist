package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.Body
import site.shoyabsiddique.wristplanner.health.BodyAge
import site.shoyabsiddique.wristplanner.health.FitnessAge
import site.shoyabsiddique.wristplanner.health.Habits
import site.shoyabsiddique.wristplanner.health.Lifestyle
import site.shoyabsiddique.wristplanner.health.Metrics
import site.shoyabsiddique.wristplanner.health.RestingReadings
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** Everything the two body ages are worked out from, read from what is stored. */
internal class BodyAges(val age: Int?, val fitness: FitnessAge?, val lifestyle: Lifestyle?, val habits: Habits)

internal fun bodyAges(): BodyAges {
    val birth = Store.birthYear
    val age = birth?.let { LocalDate.now().year - it }
    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    val day = 24 * 3_600_000L
    val today = LocalDate.now()

    val heart = Store.samples(Metric.HeartRate, now - 14 * day)
    val workouts = Store.workouts().filter { it.startedAt >= now - 90 * day }
    val seen = (Store.samples(Metric.HeartRate, now - 90 * day).map { it.value } + workouts.flatMap { it.readings }).maxOrNull()
    val perDay = Metrics.dailySteps(Store.samples(Metric.Steps, now - 14 * day), zone).filterKeys { it < today }
    val nights = Store.nights().take(14)
    val since = now - 28 * day
    val active = (workouts.map { it.startedAt } + Store.sets(since).map { it.at } + Store.cardioLog().map { it.second })
        .filter { it >= since }
        .map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        .toSet()

    val habits = Habits(
        resting = Metrics.restingHeart(
            RestingReadings.awakeStill(heart, Store.nights(), Store.samples(Metric.Steps, now - 14 * day), zone), zone,
        ),
        observedPeak = seen,
        steps = if (perDay.size >= 3) perDay.values.average().toInt() else null,
        sleepHours = if (nights.size >= 3) nights.map { it.asleep }.average() / 60.0 else null,
        sessionsPerWeek = active.size / 4.0,
    )
    val male = Store.male
    val body = currentBody()
    return BodyAges(
        age,
        if (age != null && male != null) BodyAge.fitnessAge(male, age, habits.resting, habits.observedPeak) else null,
        age?.let { BodyAge.lifestyle(it, body, habits) },
        habits,
    )
}

/** The typed-in body details, or null until sex, height and weight are all set. */
private fun currentBody(): Body? {
    val male = Store.male ?: return null
    val height = Store.heightCm ?: return null
    val weight = Store.weightTenths ?: return null
    return Body(male, height, weight / 10.0, Store.waistCm)
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = Fit.Label)

private fun yearsText(years: Double): String {
    val whole = Math.round(abs(years))
    return if (whole == 0L) "same as your age" else "$whole ${if (whole == 1L) "year" else "years"} ${if (years < 0) "younger" else "older"}"
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(CircleShape).background(if (on) Fit.Lime else Fit.Raised).clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        color = if (on) Color.Black else Color.White,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
internal fun BodyPage() {
    val revision by Store.revision.collectAsState()
    val result = remember(revision) { bodyAges() }
    val age = result.age

    AppCard(padding = 18) {
        Text("Fitness age", style = MaterialTheme.typography.titleMedium)
        val fitness = result.fitness
        if (fitness == null || age == null) {
            Note(
                when {
                    age == null -> "Add your birth year below"
                    Store.male == null -> "Choose male or female below"
                    else -> "Needs a few days of heart rate readings"
                },
            )
            BigNumber("–", "", Fit.Green, size = 48)
        } else {
            BigNumber("%.0f".format(fitness.age), "years", Fit.Green, size = 48)
            Note(yearsText(fitness.age - age) + " than your calendar age of $age")
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column2("Fitness (VO2max)", "%.0f".format(fitness.vo2max))
                Column2("Resting", "${fitness.resting} bpm")
                Column2("Peak used", "${fitness.peak} bpm")
            }
            Note("How well your heart and lungs perform, set against typical people. A lower resting heart rate and hard workouts that raise your peak both move it younger.")
        }
    }

    AppCard(padding = 18) {
        Text("Lifestyle age", style = MaterialTheme.typography.titleMedium)
        val lifestyle = result.lifestyle
        if (lifestyle == null || age == null) {
            Note(if (age == null) "Add your birth year below" else "Needs data for at least three of the factors")
            BigNumber("–", "", Fit.Lime, size = 48)
        } else {
            BigNumber("%.0f".format(lifestyle.age), "years", Fit.Lime, size = 48)
            Note(yearsText(lifestyle.age - age) + " than your calendar age of $age")
        }
        BodyAge.factors(currentBody(), result.habits).forEach { factor ->
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(factor.name, style = MaterialTheme.typography.bodyLarge)
                    Note(factor.detail)
                }
                val years = factor.years
                Text(
                    if (years == null) "–" else if (abs(years) < 0.05) "0" else "%+.1f".format(years),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (years == null) Fit.Label else if (years < 0) Fit.Green else if (years > 0) StrainOrange else Color.White,
                )
            }
        }
        if (lifestyle != null) Note("Years added or taken off, capped at 8 in total")
    }

    ProfileCard()
    Note(
        "These are estimates, not diagnoses. Fitness age uses a published heart rate formula and approximate " +
            "population norms, so expect it to be off by several years, more so with wrist readings. " +
            "Lifestyle age adds up rough effects found in large studies and is not a validated model. " +
            "For a measured age, use the blood test one.",
    )
}

@Composable
private fun Column2(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ProfileCard() {
    val revision by Store.revision.collectAsState()
    var year by remember { mutableStateOf(Store.birthYear?.toString() ?: "") }
    val male = remember(revision) { Store.male }
    val height = remember(revision) { Store.heightCm }
    val weight = remember(revision) { Store.weightTenths }
    val waist = remember(revision) { Store.waistCm }

    AppCard(padding = 18) {
        Text("About you", style = MaterialTheme.typography.titleMedium)
        Note("Kept on this phone. Used only for these estimates.")
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Male", male == true) { Store.male = true }
            Chip("Female", male == false) { Store.male = false }
        }
        OutlinedTextField(
            year,
            {
                year = it.filter(Char::isDigit).take(4)
                year.toIntOrNull()?.takeIf { y -> y in 1900..LocalDate.now().year - 15 }?.let { y -> Store.birthYear = y }
            },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Birth year, like 1995") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stepper("Height", height?.let { "$it cm" } ?: "–",
                { Store.heightCm = ((height ?: 170) - 1).coerceAtLeast(100) },
                { Store.heightCm = ((height ?: 169) + 1).coerceAtMost(230) })
            Stepper("Weight", weight?.let { "%.1f kg".format(it / 10.0) } ?: "–",
                { Store.weightTenths = ((weight ?: 700) - 5).coerceAtLeast(300) },
                { Store.weightTenths = ((weight ?: 695) + 5).coerceAtMost(2000) })
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stepper("Waist (optional)", waist?.let { "$it cm" } ?: "–",
                { Store.waistCm = ((waist ?: 80) - 1).coerceAtLeast(40) },
                { Store.waistCm = ((waist ?: 79) + 1).coerceAtMost(200) })
        }
        if (waist != null) TextButton(onClick = { Store.waistCm = null }, modifier = Modifier.fillMaxWidth()) { Text("Clear waist") }
        Note("Measure the waist at the belly button. With it, the lifestyle age uses waist to height, which says more than weight alone.")
    }
}
