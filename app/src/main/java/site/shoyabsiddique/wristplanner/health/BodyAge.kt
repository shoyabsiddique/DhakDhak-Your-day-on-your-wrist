package site.shoyabsiddique.wristplanner.health

import kotlin.math.max
import kotlin.math.roundToInt

/** What the person typed in. [waistCm] is optional. */
data class Body(val male: Boolean, val heightCm: Int, val weightKg: Double, val waistCm: Int?)

/** What the watch and the app have recorded; null where there is not enough yet. */
data class Habits(
    val resting: Int?,
    val observedPeak: Int?,
    val steps: Int?,
    val sleepHours: Double?,
    val sessionsPerWeek: Double,
)

/** The age at which an average person has the same aerobic fitness. */
data class FitnessAge(val age: Double, val vo2max: Double, val resting: Int, val peak: Int)

/** [years] is how many years this adds (positive) or takes off (negative); null when there is no data. */
data class Factor(val name: String, val years: Double?, val detail: String)

data class Lifestyle(val age: Double, val factors: List<Factor>)

object BodyAge {
    /** Tanaka's estimate of the highest heart rate, unless a higher one was actually seen. */
    fun peakHeart(age: Int, observed: Int?): Int =
        max((208 - 0.7 * age).roundToInt(), observed?.takeIf { it in 100..220 } ?: 0)

    /** Uth's estimate of VO2max (ml/kg/min) from the highest and the resting heart rate. */
    fun vo2max(resting: Int, peak: Int): Double = 15.3 * peak / resting

    // Approximate population medians (ml/kg/min) at the middle of each decade, from the published
    // Cooper Institute and ACSM tables. Beyond the ends the last slope carries on.
    private val ages = doubleArrayOf(25.0, 35.0, 45.0, 55.0, 65.0)
    private val menMedian = doubleArrayOf(42.0, 40.0, 37.0, 34.0, 30.0)
    private val womenMedian = doubleArrayOf(36.0, 34.0, 31.0, 28.0, 25.0)

    fun medianVo2(male: Boolean, age: Double): Double {
        val values = if (male) menMedian else womenMedian
        val i = when {
            age <= ages[1] -> 0
            age >= ages[3] -> 3
            else -> ages.indexOfLast { it <= age }
        }
        val slope = (values[i + 1] - values[i]) / (ages[i + 1] - ages[i])
        return values[i] + slope * (age - ages[i])
    }

    /** The age whose median VO2max equals [vo2], from 18 to 90. */
    fun ageForVo2(male: Boolean, vo2: Double): Double {
        var low = 18.0
        var high = 90.0
        repeat(40) {
            val mid = (low + high) / 2
            // The median falls with age, so a median above [vo2] means the age is higher.
            if (medianVo2(male, mid) > vo2) low = mid else high = mid
        }
        return (low + high) / 2
    }

    fun fitnessAge(male: Boolean, age: Int, resting: Int?, observedPeak: Int?): FitnessAge? {
        if (resting == null || resting !in 35..110) return null
        val peak = peakHeart(age, observedPeak)
        val vo2 = vo2max(resting, peak)
        return FitnessAge(ageForVo2(male, vo2), vo2, resting, peak)
    }

    /** Straight lines between the points; the first and last value hold beyond the ends. */
    fun curve(points: List<Pair<Double, Double>>, x: Double): Double {
        if (x <= points.first().first) return points.first().second
        if (x >= points.last().first) return points.last().second
        val i = points.indexOfLast { it.first <= x }
        val (x0, y0) = points[i]
        val (x1, y1) = points[i + 1]
        return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
    }

    private val stepYears = listOf(3000.0 to 3.0, 5000.0 to 1.5, 7500.0 to 0.0, 10000.0 to -1.5, 12000.0 to -2.5)
    private val sleepYears = listOf(5.0 to 2.5, 6.0 to 1.5, 7.0 to 0.0, 8.0 to 0.0, 9.0 to 0.5, 10.0 to 2.0)
    private val restingYears = listOf(50.0 to -1.5, 60.0 to -0.5, 70.0 to 1.0, 80.0 to 2.5, 90.0 to 4.0)
    private val waistYears = listOf(0.4 to -0.5, 0.5 to 0.0, 0.55 to 1.0, 0.6 to 2.5, 0.7 to 4.0)
    private val bmiYears = listOf(17.0 to 1.5, 19.0 to 0.0, 23.0 to 0.0, 25.0 to 0.5, 30.0 to 2.0, 35.0 to 3.5)
    private val sessionYears = listOf(0.0 to 1.5, 1.0 to 0.5, 2.0 to -0.5, 3.0 to -1.0, 5.0 to -1.5)

    const val LIFESTYLE_LIMIT = 8.0

    /**
     * Calendar age plus or minus years for how you live. The weights are rough, taken from large
     * studies of steps, sleep, resting heart rate, body size and exercise; the sum is not a validated
     * model. Null until at least three of the factors have data.
     */
    fun lifestyle(age: Int, body: Body?, habits: Habits): Lifestyle? {
        val factors = factors(body, habits)
        if (factors.count { it.years != null } < 3) return null
        val total = factors.sumOf { it.years ?: 0.0 }.coerceIn(-LIFESTYLE_LIMIT, LIFESTYLE_LIMIT)
        return Lifestyle(age + total, factors)
    }

    /** Each factor with its years, or without them where there is no data yet. */
    fun factors(body: Body?, habits: Habits): List<Factor> =
        listOf(
            habits.steps?.let { Factor("Daily steps", curve(stepYears, it.toDouble()), "%,d a day, last two weeks".format(it)) }
                ?: Factor("Daily steps", null, "needs 3 days of steps"),
            habits.sleepHours?.let { Factor("Sleep", curve(sleepYears, it), "%.1f h a night".format(it)) }
                ?: Factor("Sleep", null, "needs 3 nights"),
            habits.resting?.let { Factor("Resting heart rate", curve(restingYears, it.toDouble()), "$it bpm") }
                ?: Factor("Resting heart rate", null, "needs heart readings"),
            bodyFactor(body),
            Factor(
                "Exercise", curve(sessionYears, habits.sessionsPerWeek),
                "%.1f sessions a week, last four weeks".format(habits.sessionsPerWeek),
            ),
        )

    private fun bodyFactor(body: Body?): Factor {
        if (body == null) return Factor("Body size", null, "add height and weight")
        val waist = body.waistCm
        if (waist != null) {
            val ratio = waist.toDouble() / body.heightCm
            return Factor("Waist to height", curve(waistYears, ratio), "%.2f".format(ratio))
        }
        val metres = body.heightCm / 100.0
        val bmi = body.weightKg / (metres * metres)
        return Factor("Body mass index", curve(bmiYears, bmi), "%.1f".format(bmi))
    }
}
