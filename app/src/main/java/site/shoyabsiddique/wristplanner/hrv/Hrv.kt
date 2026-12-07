package site.shoyabsiddique.wristplanner.hrv

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** [rmssd] is the beat-to-beat variability in milliseconds, [pulse] the average in bpm. */
data class HrvResult(val rmssd: Int, val pulse: Int, val beats: Int)

/** Turns the brightness of a lit fingertip over time into heartbeat timings. */
object Hrv {
    private const val SHORTEST = 0.33
    private const val LONGEST = 1.5

    /** The signal with slow drift and frame noise removed. A heartbeat is a peak. */
    fun clean(times: DoubleArray, values: DoubleArray): DoubleArray {
        val level = movingMean(times, values, 0.5)
        // More blood in the finger lets less light through, so the sign is flipped.
        val flat = DoubleArray(values.size) { level[it] - values[it] }
        return movingMean(times, flat, 0.07)
    }

    private fun movingMean(times: DoubleArray, values: DoubleArray, halfWidth: Double): DoubleArray {
        var from = 0
        var to = 0
        var sum = 0.0
        return DoubleArray(values.size) { i ->
            while (to < values.size && times[to] <= times[i] + halfWidth) sum += values[to++]
            while (times[from] < times[i] - halfWidth) sum -= values[from++]
            sum / (to - from)
        }
    }

    /**
     * The time of each heartbeat, in seconds; [times] are in seconds and rising.
     * A beat is timed where the wave climbs fastest: that edge is sharp, while the top
     * of the wave is rounded and moves about with noise.
     */
    fun beats(times: DoubleArray, values: DoubleArray): List<Double> {
        val signal = clean(times, values)
        val slope = DoubleArray(signal.size) {
            val before = maxOf(0, it - 1)
            val after = minOf(signal.size - 1, it + 1)
            (signal[after] - signal[before]) / (times[after] - times[before])
        }
        val power = movingMean(times, DoubleArray(slope.size) { slope[it] * slope[it] }, 2.0)
        val found = mutableListOf<Double>()
        for (i in 1 until slope.size - 1) {
            val y = slope[i]
            if (y <= 0.5 * sqrt(power[i]) || y <= slope[i - 1] || y < slope[i + 1]) continue
            var steepest = true
            var j = i - 2
            while (steepest && j >= 0 && times[i] - times[j] <= SHORTEST) steepest = slope[j--] <= y
            j = i + 2
            while (steepest && j < slope.size && times[j] - times[i] <= SHORTEST) steepest = slope[j++] <= y
            if (!steepest) continue
            // A camera frame is 33 ms wide; a curve through three frames places the beat between them.
            val bend = slope[i - 1] - 2 * y + slope[i + 1]
            val shift = if (bend == 0.0) 0.0 else 0.5 * (slope[i - 1] - slope[i + 1]) / bend
            found += times[i] + shift * (times[i + 1] - times[i - 1]) / 2
        }
        return found
    }

    /** Null when the recording is too short or too uneven to trust. */
    fun analyse(times: DoubleArray, values: DoubleArray): HrvResult? {
        val gaps = beats(times, values).zipWithNext { a, b -> b - a }
        // A gap far from its neighbours is a missed or imagined beat, not a real change.
        val good = gaps.mapIndexed { i, gap ->
            val near = gaps.subList(maxOf(0, i - 2), minOf(gaps.size, i + 3)).sorted()
            gap in SHORTEST..LONGEST && abs(gap - near[near.size / 2]) <= 0.2 * near[near.size / 2]
        }
        val kept = gaps.filterIndexed { i, _ -> good[i] }
        val changes = (1 until gaps.size).filter { good[it] && good[it - 1] }.map { gaps[it] - gaps[it - 1] }
        if (kept.size < 30 || changes.size < 20 || kept.size < 0.85 * gaps.size) return null
        return HrvResult(
            rmssd = (sqrt(changes.sumOf { it * it } / changes.size) * 1000).roundToInt(),
            pulse = (60 / kept.average()).roundToInt(),
            beats = kept.size + 1,
        )
    }

    const val BASELINE_READINGS = 5

    /** How [value] compares with the person's own earlier readings. */
    fun compare(value: Int, earlier: List<Int>): String {
        if (earlier.size < BASELINE_READINGS) {
            return "Building your usual range: ${earlier.size + 1} of ${BASELINE_READINGS + 1} readings. " +
                "Measure at the same time each day."
        }
        val usual = earlier.sorted()[earlier.size / 2]
        return when {
            value < usual * 0.8 -> "Lower than your usual $usual ms. Stress, poor sleep or illness can do this."
            value > usual * 1.2 -> "Higher than your usual $usual ms."
            else -> "Close to your usual $usual ms."
        }
    }
}
