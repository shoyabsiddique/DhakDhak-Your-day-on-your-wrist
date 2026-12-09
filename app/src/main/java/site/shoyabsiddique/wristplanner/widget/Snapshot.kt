package site.shoyabsiddique.wristplanner.widget

import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.Metrics
import site.shoyabsiddique.wristplanner.health.Zone
import site.shoyabsiddique.wristplanner.reminders.Entry
import site.shoyabsiddique.wristplanner.reminders.entries
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.workout.Workout
import java.time.LocalDate

/** One row of the checklist widget. */
data class Task(val title: String, val time: String, val done: Boolean, val reminderId: Long, val at: Long)

/** Everything the widgets draw, read once so that every widget shows the same moment. */
class Snapshot(
    val now: Long,
    val steps: Int,
    val stepGoal: Int,
    val stepBars: List<Float>,
    val heart: Sample?,
    val heartToday: List<Sample>,
    val resting: Int?,
    val shares: List<Float>,
    val zone: Zone?,
    val done: Int,
    val planned: Int,
    val readingHours: Int,
    val readingGoal: Int,
    val next: Entry?,
    val workout: Workout?,
    val week: List<Int>,
    val streak: Int,
    val streakDots: List<Boolean>,
    val oxygen: Sample?,
    val hrv: Sample?,
    val tasks: List<Task>,
) {
    val ringSteps get() = steps / stepGoal.toFloat()
    val ringReminders get() = if (planned == 0) 0f else done / planned.toFloat()
    val ringReadings get() = readingHours / readingGoal.toFloat()

    companion object {
        private const val DAY = 86_400_000L

        fun load(): Snapshot {
            val now = System.currentTimeMillis()
            val today = LocalDate.now()
            val dayStart = today.atStartOfDay().millis()
            val dayEnd = today.plusDays(1).atStartOfDay().millis()
            val goal = Store.stepGoal
            val max = Store.maxHeartRate

            val stepSamples = Store.samples(Metric.Steps, dayStart - 29 * DAY)
            val daily = Metrics.dailySteps(stepSamples)
            val todaySteps = Store.samples(Metric.Steps, dayStart)
            val bars = FloatArray(24)
            todaySteps.zipWithNext().forEach { (a, b) -> bars[localTime(b.at).hour] += (b.value - a.value).coerceAtLeast(0).toFloat() }

            val week = Store.samples(Metric.HeartRate, now - 7 * DAY)
            val heartToday = week.filter { it.at >= dayStart }
            val remaining = entries(dayStart, dayEnd)
            val reminders = Store.reminders().associateBy { it.id }
            val doneMarks = Store.marks(dayStart).filter { it.status == "done" && it.at in dayStart until dayEnd }
                .sortedBy { it.at }
            val upcoming = remaining.sortedBy { it.shownAt }.take(3)
            val finished = doneMarks.mapNotNull { m -> reminders[m.reminderId]?.let { Task(it.title, hhmm(m.at), true, it.id, m.at) } }
                .takeLast(5 - upcoming.size)
            val tasks = finished + upcoming.map { Task(it.reminder.title, hhmm(it.shownAt), false, it.reminder.id, it.at) }

            return Snapshot(
                now = now,
                steps = daily[today] ?: 0,
                stepGoal = goal,
                stepBars = bars.toList(),
                heart = heartToday.lastOrNull() ?: Store.latest(Metric.HeartRate),
                heartToday = heartToday,
                resting = Metrics.restingHeart(week),
                shares = Metrics.zoneShares(heartToday, max),
                zone = heartToday.lastOrNull()?.let { Zone.of(it.value, max) },
                done = doneMarks.size,
                planned = doneMarks.size + remaining.size,
                readingHours = heartToday.map { localTime(it.at).hour }.toSet().size,
                readingGoal = Store.readingGoal,
                next = Store.let { entries(now, now + 7 * DAY).firstOrNull() },
                workout = Store.workouts().firstOrNull(),
                week = (6 downTo 0).map { daily[today.minusDays(it.toLong())] ?: 0 },
                streak = Metrics.streak(daily, goal, today),
                streakDots = (6 downTo 0).map { (daily[today.minusDays(it.toLong())] ?: 0) >= goal },
                oxygen = Store.latest(Metric.SpO2),
                hrv = Store.latest(Metric.Hrv),
                tasks = tasks,
            )
        }

        private fun hhmm(at: Long) = localTime(at).let { "%02d:%02d".format(it.hour, it.minute) }
    }
}
