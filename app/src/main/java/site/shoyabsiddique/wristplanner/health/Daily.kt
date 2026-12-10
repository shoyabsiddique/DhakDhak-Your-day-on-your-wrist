package site.shoyabsiddique.wristplanner.health

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

enum class Standing(val label: String) {
    Learning("Still learning your usual"), Low("Lower than usual"), Usual("In your usual range"), High("Higher than usual")
}

/** What one habit's days looked like against the others. [difference] is "with" minus "without". */
data class Effect(val habit: String, val difference: Int, val with: Int, val without: Int)

data class Cycle(val day: Int, val length: Int, val next: LocalDate, val learned: Boolean)

object Daily {
    const val USUAL_NEEDS = 7
    const val EFFECT_NEEDS = 3
    private const val ASSUMED_CYCLE = 28

    /** The middle eight tenths of past days, or null with too few of them. */
    fun usualRange(past: List<Int>): IntRange? {
        if (past.size < USUAL_NEEDS) return null
        val sorted = past.sorted()
        val last = sorted.size - 1
        return sorted[(last * 0.1).roundToInt()]..sorted[(last * 0.9).roundToInt()]
    }

    fun standing(value: Int, range: IntRange?): Standing = when {
        range == null -> Standing.Learning
        value < range.first -> Standing.Low
        value > range.last -> Standing.High
        else -> Standing.Usual
    }

    /**
     * How [outcome], measured the morning after, differs between days with a habit and journal days without it.
     * Only days the journal was filled in count, and each side needs [EFFECT_NEEDS] of them.
     */
    fun effects(journal: Map<LocalDate, Set<String>>, outcome: Map<LocalDate, Int>): List<Effect> =
        journal.values.flatten().toSet().mapNotNull { habit ->
            val measured = journal.mapNotNull { (date, habits) -> outcome[date.plusDays(1)]?.let { (habit in habits) to it } }
            val with = measured.filter { it.first }.map { it.second }
            val without = measured.filterNot { it.first }.map { it.second }
            if (with.size < EFFECT_NEEDS || without.size < EFFECT_NEEDS) null
            else Effect(habit, (with.average() - without.average()).roundToInt(), with.size, without.size)
        }.sortedByDescending { kotlin.math.abs(it.difference) }

    /** Where today falls, from the first days of past periods. Assumes 28 days until two are known. */
    fun cycle(starts: Collection<LocalDate>, today: LocalDate): Cycle? {
        val sorted = starts.filter { it <= today }.sorted()
        val last = sorted.lastOrNull() ?: return null
        // Gaps far outside a normal cycle are most likely a period that was not logged.
        val gaps = sorted.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }.filter { it in 15..60 }.takeLast(6)
        val length = if (gaps.isEmpty()) ASSUMED_CYCLE else gaps.average().roundToInt()
        return Cycle(ChronoUnit.DAYS.between(last, today).toInt() + 1, length, last.plusDays(length.toLong()), gaps.isNotEmpty())
    }
}
