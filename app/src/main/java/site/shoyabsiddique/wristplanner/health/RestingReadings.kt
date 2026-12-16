package site.shoyabsiddique.wristplanner.health

import site.shoyabsiddique.wristplanner.data.Sample
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Heart readings sorted by whether the wearer was asleep, for the two kinds of resting rate. */
object RestingReadings {
    private const val TEN_MINUTES = 10 * 60_000L
    private const val WALKING_STEPS = 50

    /** The readings taken during each night, by the day the sleeper woke. */
    fun asleep(heart: List<Sample>, nights: List<Night>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, List<Sample>> =
        nights.associate { night ->
            val from = night.bedtime.atZone(zone).toInstant().toEpochMilli()
            val to = night.wake.atZone(zone).toInstant().toEpochMilli()
            night.date to heart.filter { it.at in from until to }
        }

    /**
     * Readings taken awake and not walking. On a day with no recorded night the hours before 10:00 and
     * from 22:00 are left out too, as they may well have been slept.
     */
    fun awakeStill(heart: List<Sample>, nights: List<Night>, steps: List<Sample>, zone: ZoneId = ZoneId.systemDefault()): List<Sample> {
        val spans = nights.map { it.bedtime.atZone(zone).toInstant().toEpochMilli() to it.wake.atZone(zone).toInstant().toEpochMilli() }
        val recorded = nights.map { it.date }.toSet()
        val stepsByDay = steps.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
        return heart.filter { beat ->
            val time = Instant.ofEpochMilli(beat.at).atZone(zone)
            val date = time.toLocalDate()
            val unknown = (time.hour < 10 && date !in recorded) || (time.hour >= 22 && date.plusDays(1) !in recorded)
            val near = stepsByDay[date].orEmpty().filter { it.at in beat.at - TEN_MINUTES..beat.at }
            val walking = near.isNotEmpty() && near.maxOf { it.value } - near.minOf { it.value } > WALKING_STEPS
            !unknown && !walking && spans.none { beat.at >= it.first && beat.at < it.second }
        }
    }
}
