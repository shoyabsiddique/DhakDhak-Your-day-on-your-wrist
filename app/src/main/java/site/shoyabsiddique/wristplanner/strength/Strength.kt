package site.shoyabsiddique.wristplanner.strength

import kotlin.math.roundToInt

enum class Muscle { Chest, Back, Shoulders, Arms, Legs, Core }

data class Exercise(val name: String, val muscle: Muscle, val barbell: Boolean = false)

/** One exercise as planned in a routine. A weight of 0 means bodyweight. */
data class Planned(val name: String, val muscle: Muscle, val sets: Int, val reps: Int, val weight: Double, val rest: Int)

data class Routine(val id: Long, val name: String, val exercises: List<Planned>)

/** One set as it was done. */
data class SetLog(val at: Long, val exercise: String, val muscle: Muscle, val weight: Double, val reps: Int)

enum class Freshness { Fresh, Recovering, Tired }

object Strength {
    const val BAR = 20.0
    private val plates = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
    private const val RECOVERY_HOURS = 72.0

    val library = listOf(
        Exercise("Bench press", Muscle.Chest, true), Exercise("Incline dumbbell press", Muscle.Chest),
        Exercise("Push-up", Muscle.Chest), Exercise("Cable fly", Muscle.Chest),
        Exercise("Deadlift", Muscle.Back, true), Exercise("Barbell row", Muscle.Back, true),
        Exercise("Pull-up", Muscle.Back), Exercise("Lat pulldown", Muscle.Back), Exercise("Seated cable row", Muscle.Back),
        Exercise("Overhead press", Muscle.Shoulders, true), Exercise("Dumbbell shoulder press", Muscle.Shoulders),
        Exercise("Lateral raise", Muscle.Shoulders), Exercise("Face pull", Muscle.Shoulders),
        Exercise("Barbell curl", Muscle.Arms, true), Exercise("Dumbbell curl", Muscle.Arms),
        Exercise("Triceps pushdown", Muscle.Arms), Exercise("Dips", Muscle.Arms),
        Exercise("Squat", Muscle.Legs, true), Exercise("Romanian deadlift", Muscle.Legs, true),
        Exercise("Leg press", Muscle.Legs), Exercise("Lunge", Muscle.Legs), Exercise("Leg curl", Muscle.Legs),
        Exercise("Calf raise", Muscle.Legs),
        Exercise("Plank", Muscle.Core), Exercise("Crunch", Muscle.Core), Exercise("Hanging leg raise", Muscle.Core),
    )

    /** The heaviest single lift this set suggests (Epley). Without weight there is nothing to estimate. */
    fun oneRepMax(weight: Double, reps: Int): Double = when {
        weight <= 0 || reps <= 0 -> 0.0
        reps == 1 -> weight
        else -> weight * (1 + reps / 30.0)
    }

    /** The plates to put on each side of a 20 kg bar, heaviest first. */
    fun platesPerSide(total: Double): List<Double> {
        var left = (total - BAR) / 2
        val result = mutableListOf<Double>()
        for (plate in plates) {
            while (left >= plate - 0.001) {
                result += plate
                left -= plate
            }
        }
        return result
    }

    /**
     * 0 to 100. Every set tires its muscle and the effect fades over three days;
     * about ten fresh sets empty it.
     */
    fun freshness(sets: List<SetLog>, muscle: Muscle, now: Long): Int {
        val fatigue = sets.filter { it.muscle == muscle && it.at <= now }.sumOf {
            (1 - (now - it.at) / 3_600_000.0 / RECOVERY_HOURS).coerceAtLeast(0.0)
        }
        return (100 - fatigue * 10).roundToInt().coerceIn(0, 100)
    }

    fun state(freshness: Int): Freshness = when {
        freshness >= 70 -> Freshness.Fresh
        freshness >= 40 -> Freshness.Recovering
        else -> Freshness.Tired
    }

    /** "40" or "42.5". */
    fun kg(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
}
