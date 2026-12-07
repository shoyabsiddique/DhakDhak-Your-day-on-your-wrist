package site.shoyabsiddique.wristplanner.report

import site.shoyabsiddique.wristplanner.data.Sample
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class Spread(val average: Int, val low: Int, val high: Int, val count: Int)

fun spread(values: List<Int>): Spread? =
    if (values.isEmpty()) null
    else Spread(values.average().roundToInt(), values.min(), values.max(), values.size)

data class Day(val date: LocalDate, val heart: Spread?, val oxygen: Spread?, val steps: Int?, val hrv: Spread?)

data class Report(
    val from: LocalDate,
    val to: LocalDate,
    val days: List<Day>,
    val heart: Spread?,
    val oxygen: Spread?,
    /** Average of the days that have a step count. */
    val steps: Int?,
    val bestSteps: Day?,
    val hrv: Spread?,
)

/** Summarises the days [from]..[to]; samples outside them are ignored. */
fun report(
    from: LocalDate,
    to: LocalDate,
    heart: List<Sample>,
    oxygen: List<Sample>,
    steps: List<Sample>,
    hrv: List<Sample>,
    zone: ZoneId = ZoneId.systemDefault(),
): Report {
    fun byDay(samples: List<Sample>) = samples
        .groupBy({ Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }, { it.value })
        .filterKeys { it >= from && it <= to }
    val h = byDay(heart)
    val o = byDay(oxygen)
    val s = byDay(steps)
    val v = byDay(hrv)
    val days = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.map { date ->
        // The watch reports a running total, so a day counts at its highest.
        Day(date, spread(h[date].orEmpty()), spread(o[date].orEmpty()), s[date]?.max(), spread(v[date].orEmpty()))
    }.toList()
    val counted = days.filter { it.steps != null }
    return Report(
        from = from,
        to = to,
        days = days,
        heart = spread(h.values.flatten()),
        oxygen = spread(o.values.flatten()),
        steps = spread(counted.map { it.steps!! })?.average,
        bestSteps = counted.maxByOrNull { it.steps!! },
        hrv = spread(v.values.flatten()),
    )
}
