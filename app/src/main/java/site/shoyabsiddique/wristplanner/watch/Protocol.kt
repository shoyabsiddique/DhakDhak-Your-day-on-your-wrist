package site.shoyabsiddique.wristplanner.watch

import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * MoYoung packet formats, as confirmed on the NF 1_99C1.
 * Outgoing: FE EA 10 <total length> <command> <payload>. Replies start FE EA 20.
 */
object Protocol {
    const val CMD_ALARM = 0x11
    const val CMD_TIME = 0x31
    const val CMD_SLEEP = 0x32
    const val CMD_PAST_SLEEP = 0x33
    const val CMD_HEART_HISTORY = 0x35
    const val CMD_MESSAGE = 0x41
    const val CMD_FIND_WATCH = 0x61
    const val CMD_FIND_PHONE = 0x62
    const val CMD_MEDIA = 0x67
    const val CMD_SPO2 = 0x6B
    const val CMD_HEART_RATE = 0x6D

    const val MEDIA_PREVIOUS = 0x01
    const val MEDIA_NEXT = 0x02
    const val MEDIA_VOLUME_UP = 0x04
    const val MEDIA_VOLUME_DOWN = 0x05
    const val MEDIA_PLAY_PAUSE = 0x06

    /** The only alarm slot used, so the user's other watch alarms are left alone. */
    private const val ALARM_SLOT = 2
    private const val MAX_MESSAGE_BYTES = 200
    const val CHUNK = 20

    fun frame(command: Int, payload: ByteArray = ByteArray(0)): ByteArray =
        byteArrayOf(0xFE.toByte(), 0xEA.toByte(), 0x10, (payload.size + 5).toByte(), command.toByte()) + payload

    fun chunks(packet: ByteArray): List<ByteArray> =
        (packet.indices step CHUNK).map { packet.copyOfRange(it, minOf(it + CHUNK, packet.size)) }

    /** Type 11 is "other app". Long text is cut on a character boundary. */
    fun message(text: String): ByteArray {
        var cut = text
        while (cut.toByteArray().size > MAX_MESSAGE_BYTES) cut = cut.dropLast(1)
        if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut = cut.dropLast(1)
        return frame(CMD_MESSAGE, byteArrayOf(11) + cut.toByteArray())
    }

    fun findWatch() = frame(CMD_FIND_WATCH)

    /** The watch expects local wall-clock time encoded as if it were UTC+8. */
    fun time(now: LocalDateTime): ByteArray {
        val stamp = now.toEpochSecond(ZoneOffset.UTC) - 8 * 3600
        return frame(CMD_TIME, int32(stamp) + byteArrayOf(8))
    }

    /** A one-time alarm on [at], or switches the slot off when [at] is null. */
    fun alarm(at: LocalDateTime?): ByteArray {
        if (at == null) return frame(CMD_ALARM, byteArrayOf(ALARM_SLOT.toByte(), 0, 0, 0, 0, 0, 0, 0))
        val date = ((at.year - 2015) shl 12) + (at.monthValue shl 8) + at.dayOfMonth
        return frame(
            CMD_ALARM,
            byteArrayOf(
                ALARM_SLOT.toByte(), 1, 0, at.hour.toByte(), at.minute.toByte(),
                (date shr 8).toByte(), date.toByte(), 0,
            ),
        )
    }

    fun measure(command: Int, start: Boolean) = frame(command, byteArrayOf(if (start) 0 else 0xFF.toByte()))

    /** Tells the watch the phone volume (0..16) so its slider is in the right place. */
    fun volume(level: Int) = frame(CMD_MEDIA, byteArrayOf(0x0C, level.coerceIn(0, 16).toByte()))

    const val HEART_HISTORY_PARTS = 4

    /**
     * Asks for one of the four parts of the readings the watch took by itself. The watch answers
     * with the part asked for; some firmware also sends the rest unasked.
     */
    fun heartHistory(part: Int = 0) = frame(CMD_HEART_HISTORY, byteArrayOf(part.toByte()))

    /**
     * The parts (keyed by index) hold one value per five minutes from midnight, over a rolling
     * day: a slot later than [now] is still yesterday's. The last ten minutes are skipped,
     * because their slot may not have been overwritten yet.
     */
    fun heartReadings(parts: Map<Int, List<Int>>, now: LocalDateTime): List<Pair<LocalDateTime, Int>> {
        if ((0 until HEART_HISTORY_PARTS).any { it !in parts }) return emptyList()
        val values = (0 until HEART_HISTORY_PARTS).flatMap { parts.getValue(it) }
        val midnight = now.toLocalDate().atStartOfDay()
        return values.take(288).mapIndexedNotNull { slot, value ->
            if (value !in 30..240) return@mapIndexedNotNull null
            val today = midnight.plusMinutes(slot * 5L)
            when {
                today.isAfter(now) -> today.minusDays(1) to value
                today.isAfter(now.minusMinutes(10)) -> null
                else -> today to value
            }
        }
    }

    data class Reply(val command: Int, val payload: List<Int>)

    fun parse(data: ByteArray): Reply? {
        if (data.size < 5 || data[0] != 0xFE.toByte() || data[1] != 0xEA.toByte()) return null
        return Reply(data[4].toInt() and 0xFF, data.drop(5).map { it.toInt() and 0xFF })
    }

    /** Characteristic FEE1: three little-endian bytes of steps come first. */
    fun steps(data: ByteArray): Int? =
        if (data.size < 3) null
        else (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8) or ((data[2].toInt() and 0xFF) shl 16)

    internal fun int32(value: Long) =
        byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
}
