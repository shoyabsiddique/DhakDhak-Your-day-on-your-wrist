package site.shoyabsiddique.wristplanner.workout

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** An interval session. All lengths are in seconds; warm-up, rest and cool-down may be 0. */
data class Cardio(val id: Long, val name: String, val warmup: Int, val work: Int, val rest: Int, val rounds: Int, val cooldown: Int)

/** One stretch of a session. [round] is 0 outside the intervals. */
data class Phase(val name: String, val seconds: Int, val round: Int = 0)

/** What a plan puts on one weekday: a strength routine or a cardio session. */
data class Slot(val cardio: Boolean, val id: Long)

/** [days] is keyed by weekday, 1 for Monday to 7 for Sunday; a missing day is rest. */
data class Plan(val name: String, val start: LocalDate, val weeks: Int, val days: Map<Int, Slot>)

object Training {
    val presets = listOf(
        Cardio(1, "Run and walk", 300, 60, 90, 8, 300),
        Cardio(2, "Short intervals", 180, 30, 30, 10, 180),
        Cardio(3, "Tabata", 120, 20, 10, 8, 120),
    )

    /** The session in order. There is no rest after the last round. */
    fun phases(cardio: Cardio): List<Phase> = buildList {
        if (cardio.warmup > 0) add(Phase("Warm up", cardio.warmup))
        for (round in 1..cardio.rounds) {
            add(Phase("Go", cardio.work, round))
            if (cardio.rest > 0 && round < cardio.rounds) add(Phase("Rest", cardio.rest, round))
        }
        if (cardio.cooldown > 0) add(Phase("Cool down", cardio.cooldown))
    }

    /** The phase running after [elapsed] seconds and the seconds left in it; null once it is over. */
    fun position(phases: List<Phase>, elapsed: Int): Pair<Int, Int>? {
        var passed = 0
        phases.forEachIndexed { index, phase ->
            if (elapsed < passed + phase.seconds) return index to passed + phase.seconds - elapsed
            passed += phase.seconds
        }
        return null
    }

    fun length(cardio: Cardio): Int = phases(cardio).sumOf { it.seconds }

    private fun monday(date: LocalDate) = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Which week of the plan [today] is in, counting calendar weeks from 1. */
    fun week(plan: Plan, today: LocalDate): Int = (ChronoUnit.WEEKS.between(monday(plan.start), monday(today)).toInt() + 1).coerceAtLeast(1)

    /** The seven dates of the week holding [today], Monday first. */
    fun weekDates(today: LocalDate): List<LocalDate> = (0L..6L).map { monday(today).plusDays(it) }
}
