package site.shoyabsiddique.wristplanner.health

import site.shoyabsiddique.wristplanner.data.Sample
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Heart rate zones as shares of the maximum rate. */
enum class Zone(val label: String, val low: Double) {
    Rest("Rest", 0.0),
    Light("Light", 0.5),
    Cardio("Cardio", 0.7),
    Hard("Hard", 0.8),
    Peak("Peak", 0.9),
    ;

    companion object {
        fun of(bpm: Int, max: Int): Zone {
            val share = bpm / max.coerceAtLeast(1).toDouble()
            return entries.last { share >= it.low }
        }
    }
}

object Metrics {
    private fun day(at: Long, zone: ZoneId) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    /**
     * Resting rate: on each day with at least three readings, the mean of its three lowest; then the
     * mean over those days. Readings outside 35..110 are ignored (not at rest, or a bad reading).
     * With fewer readings than that, the single lowest one is used. Null with no usable reading.
     */
    fun restingHeart(samples: List<Sample>, zone: ZoneId = ZoneId.systemDefault()): Int? {
        val usable = samples.filter { it.value in 35..110 }
        if (usable.isEmpty()) return null
        val lows = usable.groupBy { day(it.at, zone) }.values
            .filter { it.size >= 3 }
            .map { list -> list.map { it.value }.sorted().take(3).average() }
        return if (lows.isEmpty()) usable.minOf { it.value } else Math.round(lows.average()).toInt()
    }

    /** Share of readings in each zone, in [Zone] order; all zeros with no readings. */
    fun zoneShares(samples: List<Sample>, max: Int): List<Float> {
        val valid = samples.filter { it.value in 30..240 }
        if (valid.isEmpty()) return Zone.entries.map { 0f }
        val counts = valid.groupingBy { Zone.of(it.value, max) }.eachCount()
        return Zone.entries.map { (counts[it] ?: 0) / valid.size.toFloat() }
    }

    /** Highest step total of each day; the watch reports a running total that starts again each day. */
    fun dailySteps(samples: List<Sample>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, Int> =
        samples.groupBy { day(it.at, zone) }.mapValues { (_, list) -> list.maxOf { it.value } }

    /**
     * Days in a row that reached [goal], ending today. A day that has not reached it yet does not break
     * the streak, so it still shows in the morning.
     */
    fun streak(steps: Map<LocalDate, Int>, goal: Int, today: LocalDate): Int {
        var day = if ((steps[today] ?: 0) >= goal) today else today.minusDays(1)
        var count = 0
        while ((steps[day] ?: 0) >= goal) {
            count++
            day = day.minusDays(1)
        }
        return count
    }
}
