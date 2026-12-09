package site.shoyabsiddique.wristplanner.workout

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * One workout the watch saved. Times are real epoch milliseconds. [heart] holds a reading about every
 * ten seconds; 0 means the watch had none for that slot.
 */
data class Workout(
    val startedAt: Long,
    val endedAt: Long,
    val type: Int,
    val seconds: Int,
    val steps: Int,
    val distance: Int,
    val calories: Int,
    val averageHeart: Int,
    val heart: List<Int>,
) {
    val name get() = WorkoutType.name(type)
    val readings get() = heart.filter { it in 30..240 }
}

object WorkoutType {
    /** 0 and 16 are confirmed on the watch; the rest are read from the vendor library's handling of each code. */
    fun name(type: Int) = when (type) {
        0 -> "Walk"
        1 -> "Run"
        3 -> "Jump Rope"
        7 -> "Pool Swim"
        8 -> "Climbing"
        16 -> "Elliptical"
        19 -> "Rowing"
        23 -> "Dumbbell"
        31 -> "Run"
        32 -> "Ride"
        49 -> "Open Water Swim"
        else -> "Workout"
    }
}

/** Reads the replies to command 0xB2, whose payloads start with a sub-command byte. */
object WorkoutProtocol {
    const val COMMAND = 0xB2

    private const val LIST = 1
    private const val INFO = 3
    private const val HEART = 5

    /** One entry of the workout list: where it sits on the watch (its id) and when it started. */
    data class Entry(val id: Int, val rawStart: Long, val type: Int)

    data class Info(
        val id: Int,
        val rawStart: Long,
        val rawEnd: Long,
        val seconds: Int,
        val averageHeart: Int,
        val type: Int,
        val steps: Int,
        val distance: Int,
        val calories: Int,
    )

    data class Heart(val id: Int, val page: Int, val last: Boolean, val values: List<Int>)

    fun listRequest() = byteArrayOf(0)
    fun infoRequest(id: Int) = byteArrayOf(2, id.toByte())

    /** The offset is big-endian. */
    fun heartRequest(id: Int, offset: Int) = byteArrayOf(4, id.toByte(), (offset shr 8).toByte(), offset.toByte())

    /** Five bytes per workout (start time, type) after the sub-command; empty slots have no time. */
    fun list(payload: List<Int>): List<Entry>? {
        if (payload.size % 5 != 1 || payload[0] != LIST) return null
        return (1 until payload.size step 5).mapNotNull { at ->
            val start = u32(payload, at)
            if (start <= 1) null else Entry(at / 5, start, payload[at + 4])
        }
    }

    fun info(payload: List<Int>): Info? {
        if (payload.size < 26 || payload[0] != INFO) return null
        val start = u32(payload, 2)
        if (start <= 1) return null
        return Info(
            id = payload[1],
            rawStart = start,
            rawEnd = u32(payload, 6),
            seconds = u16(payload, 10),
            averageHeart = payload[12],
            type = payload[13],
            steps = u32(payload, 14).toInt(),
            distance = u32(payload, 18).toInt(),
            calories = u16(payload, 22),
        )
    }

    /** The page number is big-endian and 0xFFFF marks the last page. */
    fun heart(payload: List<Int>): Heart? {
        if (payload.size < 5 || payload[0] != HEART) return null
        val page = (payload[2] shl 8) or payload[3]
        // One byte of padding sits between the page number and the readings.
        return Heart(payload[1], page, page == 0xFFFF, payload.drop(5))
    }

    /**
     * The watch keeps time as the wall clock written as if the zone were UTC+8 (the same offset the
     * app sends when it sets the time), so this undoes that for the phone's own zone.
     */
    fun realMillis(raw: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDateTime.ofEpochSecond(raw + 8 * 3600, 0, ZoneOffset.UTC).atZone(zone).toInstant().toEpochMilli()

    fun workout(info: Info, heart: List<Int>, zone: ZoneId = ZoneId.systemDefault()) = Workout(
        startedAt = realMillis(info.rawStart, zone),
        endedAt = realMillis(info.rawEnd, zone),
        type = info.type,
        seconds = info.seconds,
        steps = info.steps,
        distance = info.distance,
        calories = info.calories,
        averageHeart = info.averageHeart,
        heart = heart,
    )

    private fun u16(p: List<Int>, at: Int) = p[at] or (p[at + 1] shl 8)

    private fun u32(p: List<Int>, at: Int): Long =
        p[at].toLong() or (p[at + 1].toLong() shl 8) or (p[at + 2].toLong() shl 16) or (p[at + 3].toLong() shl 24)
}
