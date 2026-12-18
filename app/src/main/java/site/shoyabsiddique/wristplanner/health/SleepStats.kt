package site.shoyabsiddique.wristplanner.health

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What a night adds up to, beyond the stage times: efficiency, wake-ups, a score and the schedule. */
object SleepStats {
    /** A wake-up longer than this is one the sleeper probably remembers. */
    private const val LONG_AWAKE = 5
    /** An "I'm in bed" tap counts for a night that starts within this long after it. */
    private const val IN_BED_REACH = 3 * 60 * 60_000L
    /** An "I'm in bed" tap with no night to match stays waiting for this long. */
    private const val PENDING_FOR = 14 * 60 * 60_000L

    data class Summary(
        val minutesInBed: Int,
        /** Minutes asleep out of minutes in bed, as a percentage. */
        val efficiency: Int,
        val fullAwakenings: Int,
        val longAwakeMinutes: Int,
        val restlessMoments: Int,
        /** Known only when the sleeper said when they got into bed. */
        val minutesToSleep: Int?,
    )

    data class Part(val name: String, val points: Int, val max: Int)

    data class Score(val total: Int, val parts: List<Part>) {
        val label get() = when {
            total >= 90 -> "Excellent"
            total >= 80 -> "Good"
            total >= 60 -> "Fair"
            else -> "Poor"
        }
    }

    /** When sleep began: the first stage that is not Awake. */
    fun onset(night: Night): LocalDateTime = night.segments.firstOrNull { it.stage != Stage.Awake }?.start ?: night.bedtime

    /** The latest [presses] (in milliseconds) from up to three hours before the night's onset, as a time. */
    fun inBedFor(night: Night, presses: List<Long>, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime? {
        val start = onset(night).atZone(zone).toInstant().toEpochMilli()
        val press = presses.filter { it <= start && start - it <= IN_BED_REACH }.maxOrNull() ?: return null
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(press), zone)
    }

    /** The newest tap that no night has used yet, while it is still recent enough to be tonight's. */
    fun pending(nights: List<Night>, presses: List<Long>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val last = presses.lastOrNull() ?: return null
        if (now - last > PENDING_FOR || now < last) return null
        return last.takeIf { nights.none { inBedFor(it, listOf(last), zone) != null } }
    }

    fun summary(night: Night, inBed: LocalDateTime?): Summary {
        val segments = night.segments
        val first = segments.indexOfFirst { it.stage != Stage.Awake }
        val last = segments.indexOfLast { it.stage != Stage.Awake }
        val between = if (first < 0) emptyList() else segments.subList(first, last + 1).filter { it.stage == Stage.Awake }
        val long = between.filter { it.minutes > LONG_AWAKE }
        val minutesInBed = Duration.between(inBed ?: night.bedtime, night.wake).toMinutes().toInt().coerceAtLeast(1)
        return Summary(
            minutesInBed = minutesInBed,
            efficiency = (night.asleep * 100 / minutesInBed).coerceIn(0, 100),
            fullAwakenings = long.size,
            longAwakeMinutes = long.sumOf { it.minutes },
            restlessMoments = between.size - long.size,
            minutesToSleep = if (inBed == null || first < 0) null
            else Duration.between(inBed, segments[first].start).toMinutes().toInt().coerceAtLeast(0),
        )
    }

    /**
     * Our own 100-point score, in the spirit of the ones other apps give: enough sleep, time in deep
     * and REM, few long wake-ups, little restlessness and a quick start. Without a known bedtime the
     * last part is left out and the rest are scaled to 100.
     */
    fun score(night: Night, summary: Summary, goalHours: Int): Score {
        val asleep = night.asleep.coerceAtLeast(1)
        val soundShare = (night.minutes(Stage.Deep) + night.minutes(Stage.Rem)).toDouble() / asleep
        val parts = mutableListOf(
            Part("Duration", (minOf(night.asleep / (goalHours * 60.0), 1.0) * 40).roundToInt(), 40),
            Part("Sound sleep", (minOf(soundShare / 0.35, 1.0) * 25).roundToInt(), 25),
            Part("Few wake-ups", (15 - 4 * summary.fullAwakenings - summary.longAwakeMinutes / 8.0).coerceIn(0.0, 15.0).roundToInt(), 15),
            Part("Calm", (10 - 1.5 * summary.restlessMoments).coerceIn(0.0, 10.0).roundToInt(), 10),
        )
        summary.minutesToSleep?.let {
            parts.add(Part("Falling asleep", ((60 - it) / 45.0).coerceIn(0.0, 1.0).times(10).roundToInt(), 10))
        }
        return Score((parts.sumOf { it.points } * 100.0 / parts.sumOf { it.max }).roundToInt(), parts)
    }

    /** Minutes after 18:00, so a bedtime either side of midnight sorts as one evening. */
    fun eveningMinute(time: LocalDateTime) = (time.hour * 60 + time.minute - 18 * 60 + 1440) % 1440

    /** The usual spread of [values], as a standard deviation; null until there are three. */
    fun spread(values: List<Int>): Int? {
        if (values.size < 3) return null
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size).roundToInt()
    }

    /** Shorter than this is a nap or a stray piece of a night, and is left out of averages. */
    const val FULL_NIGHT = 180

    fun isFullNight(night: Night) = night.asleep >= FULL_NIGHT

    /** The average of [pick] over up to 30 nights before [night]; null with fewer than three. */
    fun usual(nights: List<Night>, night: Night, pick: (Night) -> Int): Int? {
        val earlier = nights.filter { it.date < night.date && isFullNight(it) }.sortedByDescending { it.date }.take(30)
        return if (earlier.size < 3) null else earlier.map(pick).average().roundToInt()
    }
}
