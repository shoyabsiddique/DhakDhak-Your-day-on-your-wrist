package site.shoyabsiddique.wristplanner.health

import java.time.LocalDate
import java.time.LocalDateTime

/** Stage codes as the watch sends them. */
enum class Stage(val code: Int, val label: String) {
    Awake(0, "Awake"),
    Light(1, "Light"),
    Deep(2, "Deep"),
    Rem(3, "REM"),
}

/** The moment a stage begins: the watch sends only the hour and minute. */
data class SleepMark(val stage: Stage, val minute: Int)

data class SleepSegment(val stage: Stage, val start: LocalDateTime, val end: LocalDateTime) {
    val minutes get() = java.time.Duration.between(start, end).toMinutes().toInt()
}

/** One night, named after the day the sleeper woke up. */
data class Night(val date: LocalDate, val segments: List<SleepSegment>) {
    val bedtime get() = segments.first().start
    val wake get() = segments.last().end
    val asleep get() = segments.filter { it.stage != Stage.Awake }.sumOf { it.minutes }
    fun minutes(stage: Stage) = segments.filter { it.stage == stage }.sumOf { it.minutes }
}

object Sleep {
    /** Records are three bytes each: stage, hour, minute. Null when the bytes are not that. */
    fun marks(bytes: List<Int>): List<SleepMark>? {
        if (bytes.size % 3 != 0) return null
        return bytes.chunked(3).map { (code, hour, minute) ->
            val stage = Stage.entries.firstOrNull { it.code == code } ?: return null
            if (hour > 23 || minute > 59) return null
            SleepMark(stage, hour * 60 + minute)
        }
    }

    /** Each mark lasts until the next one. The last is the waking time, on [date]; earlier times roll back past midnight. */
    fun night(date: LocalDate, marks: List<SleepMark>): Night? {
        if (marks.size < 2) return null
        var day = date
        var end = day.atStartOfDay().plusMinutes(marks.last().minute.toLong())
        val segments = mutableListOf<SleepSegment>()
        for (i in marks.size - 2 downTo 0) {
            if (marks[i].minute > marks[i + 1].minute) day = day.minusDays(1)
            val start = day.atStartOfDay().plusMinutes(marks[i].minute.toLong())
            if (start < end) segments.add(SleepSegment(marks[i].stage, start, end))
            end = start
        }
        return if (segments.isEmpty()) null else Night(date, segments.reversed())
    }

    /**
     * The date for the night the watch calls [nightsAgo] (0 to 2). The watch starts a new day
     * at 20:00, and a night cannot end later than [now].
     */
    fun wakeDate(marks: List<SleepMark>, nightsAgo: Int, now: LocalDateTime): LocalDate {
        val watchDay = if (now.hour >= 20) now.toLocalDate().plusDays(1) else now.toLocalDate()
        var date = watchDay.minusDays(nightsAgo.toLong())
        val last = marks.lastOrNull() ?: return date
        while (date.atStartOfDay().plusMinutes(last.minute.toLong()) > now) date = date.minusDays(1)
        return date
    }
}
