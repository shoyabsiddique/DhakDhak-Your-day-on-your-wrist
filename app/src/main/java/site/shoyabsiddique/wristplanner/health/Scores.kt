package site.shoyabsiddique.wristplanner.health

import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.workout.Workout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.roundToInt

/** Everything the scores are worked out from. [heart] and [hrv] are oldest first. */
data class ScoreInput(
    val now: Long,
    val heart: List<Sample>,
    val hrv: List<Sample>,
    val steps: List<Sample>,
    val workouts: List<Workout>,
    val night: Night?,
    val sleepGoalHours: Int,
    val maxHeart: Int,
    val zone: ZoneId = ZoneId.systemDefault(),
    /** Recent nights, so recovery can compare sleeping heart rates. */
    val nights: List<Night> = emptyList(),
)

/** A recovery score with the three things it was made from; a part is null when there was nothing to compare. */
data class Recovery(
    val score: Int,
    val restingToday: Int?,
    val restingUsual: Int?,
    val hrvToday: Int?,
    val hrvUsual: Int?,
    val sleep: Int,
)

enum class Stress { Low, Medium, High }

enum class Load(val label: String) { Easing("Easing off"), Balanced("Balanced"), Climbing("Climbing fast") }

data class Scores(
    val sleep: Int?,
    val recovery: Recovery?,
    /** 0 to 21; null without any heart reading or step today. */
    val strain: Float?,
    val stress: Stress?,
    /** Percent left; null until last night's sleep is known. */
    val energy: Int?,
    val load: Load?,
    /** Days with heart readings in the last four weeks, for the "still learning" notes. */
    val days: Int,
    /** The resting rate the other numbers are measured against. */
    val rest: Int,
    /** Hours since waking; null until last night's sleep is known. */
    val hoursAwake: Double?,
)

/** Estimates from a wrist watch: a guide to compare one day with another, not a measurement. */
object ScoreMath {
    const val SLEEP_TARGET_DEEP_REM = 0.4
    const val LOAD_DAYS_NEEDED = 14
    private const val FIVE_MINUTES = 5 * 60_000L

    fun sleep(night: Night, goalHours: Int): Int {
        val asleep = night.asleep
        if (asleep <= 0) return 0
        val awake = night.minutes(Stage.Awake)
        val duration = (asleep / (goalHours * 60.0)).coerceAtMost(1.0)
        val depth = ((night.minutes(Stage.Deep) + night.minutes(Stage.Rem)) / asleep.toDouble() / SLEEP_TARGET_DEEP_REM).coerceAtMost(1.0)
        val calm = 1 - (awake / (asleep + awake).toDouble() / 0.2).coerceAtMost(1.0)
        return (70 * duration + 20 * depth + 10 * calm).roundToInt()
    }

    private fun median(values: List<Int>) = values.sorted()[values.size / 2]

    /**
     * The day's load: minutes above 30% of the heart rate reserve, weighted more the harder they are,
     * plus a little for steps. Workout readings (every ten seconds) replace the five-minute ones they cover.
     */
    fun load(heart: List<Sample>, workouts: List<Workout>, steps: Int, rest: Int, max: Int): Double {
        fun effort(bpm: Int, minutes: Double): Double {
            val share = ((bpm - rest) / (max - rest).coerceAtLeast(1).toDouble()).coerceIn(0.0, 1.0)
            return if (share < 0.3) 0.0 else minutes * share * 0.64 * exp(1.92 * share)
        }
        val outside = heart.filter { s -> s.value in 30..240 && workouts.none { s.at in it.startedAt..it.endedAt } }
        val daily = outside.groupBy { it.at / FIVE_MINUTES }.values
            .sumOf { slot -> effort(slot.map { it.value }.average().roundToInt(), 5.0) }
        val trained = workouts.sumOf { w -> w.readings.sumOf { effort(it, 1.0 / 6) } }
        return daily + trained + steps / 500.0
    }

    fun strain(load: Double): Float = (21 * (1 - exp(-load / 150))).toFloat()

    const val ENERGY_PER_HOUR = 2.5
    const val ENERGY_PER_STRAIN = 2.0

    /** [raised] is how far the heart sits above its resting rate. */
    fun stressOf(raised: Int): Stress = when {
        raised < 15 -> Stress.Low
        raised < 30 -> Stress.Medium
        else -> Stress.High
    }

    fun compute(input: ScoreInput): Scores {
        val zone = input.zone
        fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val today = day(input.now)
        val first = today.minusDays(27)
        val heart = input.heart.filter { day(it.at) >= first && it.at <= input.now }
        val heartByDay = heart.groupBy { day(it.at) }
        val stepsByDay = Metrics.dailySteps(input.steps, zone)
        val workoutsByDay = input.workouts.groupBy { day(it.startedAt) }

        // Resting rate per day: the mean of its three lowest believable readings.
        val resting = heartByDay.mapNotNull { (date, list) ->
            val lows = list.map { it.value }.filter { it in 35..110 }.sorted()
            if (lows.size < 3) null else date to lows.take(3).average().roundToInt()
        }.toMap()
        val earlierResting = resting.filterKeys { it < today }.values.toList()
        val usualResting = if (earlierResting.size >= 3) median(earlierResting) else null
        val rest = usualResting ?: Metrics.restingHeart(heart, zone) ?: 60

        fun loadOn(date: LocalDate) = load(
            heartByDay[date].orEmpty(), workoutsByDay[date].orEmpty(), stepsByDay[date] ?: 0, rest, input.maxHeart,
        )

        // Recovery compares sleep with sleep: the three lowest readings of each night.
        val sleeping = RestingReadings.asleep(heart, input.nights, zone).mapNotNull { (date, list) ->
            val lows = list.map { it.value }.filter { it in 35..110 }.sorted()
            if (lows.size < 3) null else date to lows.take(3).average().roundToInt()
        }.toMap()
        val earlierSleeping = sleeping.filterKeys { it < today }.values.toList()
        val usualSleeping = if (earlierSleeping.size >= 3) median(earlierSleeping) else null

        val strain = if (heartByDay[today] == null && stepsByDay[today] == null && workoutsByDay[today] == null) null
        else strain(loadOn(today))

        val night = input.night?.takeIf { it.date == today }
        val sleep = night?.let { sleep(it, input.sleepGoalHours) }

        val hrvToday = input.hrv.lastOrNull { day(it.at) == today }?.value
        val earlierHrv = input.hrv.filter { day(it.at) < today }.map { it.value }
        val usualHrv = if (earlierHrv.size >= 5) median(earlierHrv) else null

        val recovery = sleep?.let { slept ->
            val restingToday = sleeping[today]
            val heartPart = if (restingToday != null && usualSleeping != null) {
                (70 - (restingToday - usualSleeping) * 6).coerceIn(0, 100)
            } else null
            val hrvPart = if (hrvToday != null && usualHrv != null && usualHrv > 0) {
                (70 + (hrvToday / usualHrv.toDouble() - 1) * 150).roundToInt().coerceIn(0, 100)
            } else null
            // Sleep alone is already the sleep score, so recovery needs the heart to agree or disagree.
            if (heartPart == null && hrvPart == null) return@let null
            val parts = listOfNotNull(hrvPart?.let { it to 40 }, heartPart?.let { it to 30 }, slept to 30)
            Recovery(
                score = (parts.sumOf { it.first * it.second } / parts.sumOf { it.second }.toDouble()).roundToInt(),
                restingToday = restingToday, restingUsual = usualSleeping,
                hrvToday = hrvToday, hrvUsual = usualHrv, sleep = slept,
            )
        }

        val recent = heart.filter { s ->
            s.at >= input.now - 2 * 3_600_000L && s.value in 30..240 &&
                input.workouts.none { s.at in it.startedAt..it.endedAt }
        }.map { it.value }
        val stress = if (recent.size < 3) null else stressOf(median(recent) - rest)

        val hoursAwake = sleep?.let {
            ((input.now - night.wake.atZone(zone).toInstant().toEpochMilli()) / 3_600_000.0).coerceAtLeast(0.0)
        }
        val energy = sleep?.let { slept ->
            ((recovery?.score ?: slept) - ENERGY_PER_HOUR * hoursAwake!! - ENERGY_PER_STRAIN * (strain ?: 0f))
                .roundToInt().coerceIn(5, 100)
        }

        val loads = (0L..27L).map { today.minusDays(it) }.filter { heartByDay[it] != null }.map { it to loadOn(it) }
        val load = if (loads.size < LOAD_DAYS_NEEDED) null else {
            val week = loads.filter { it.first > today.minusDays(7) }.map { it.second }
            val month = loads.map { it.second }.average()
            if (week.isEmpty() || month <= 0) null else when (week.average() / month) {
                in 0.0..<0.8 -> Load.Easing
                in 0.8..1.3 -> Load.Balanced
                else -> Load.Climbing
            }
        }

        return Scores(sleep, recovery, strain, stress, energy, load, heartByDay.size, rest, hoursAwake)
    }
}
