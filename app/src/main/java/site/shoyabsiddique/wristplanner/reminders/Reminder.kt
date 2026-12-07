package site.shoyabsiddique.wristplanner.reminders

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class Kind(val label: String, val plural: String) {
    Reminder("Reminder", "Reminders"),
    Alarm("Alarm", "Alarms"),
    Routine("Routine", "Routines"),
    Habit("Habit", "Habits"),
}

const val EVERY_DAY = 0b1111111
const val WEEKDAYS = 0b0011111
const val WEEKENDS = 0b1100000

fun DayOfWeek.bit() = 1 shl (value - 1)

/**
 * Times are minutes after midnight. [days] is a mask with Monday in bit 0; 0 means
 * once, on [date]. With [everyMinutes] above 0 it repeats from [start] to [end].
 */
data class Reminder(
    val id: Long = 0,
    val title: String,
    val start: Int,
    val end: Int = start,
    val everyMinutes: Int = 0,
    val days: Int = EVERY_DAY,
    val date: LocalDate? = null,
    val urgent: Boolean = false,
    val enabled: Boolean = true,
    val kind: Kind = Kind.Reminder,
) {
    fun timesOn(day: LocalDate): List<LocalDateTime> {
        val runs = if (days == 0) day == date else days and day.dayOfWeek.bit() != 0
        if (!runs) return emptyList()
        val minutes = if (everyMinutes > 0 && end >= start) (start..end step everyMinutes).toList() else listOf(start)
        return minutes.map { day.atTime(LocalTime.of(it / 60, it % 60)) }
    }

    /** The first time strictly after [after], or null when a one-off has passed. */
    fun next(after: LocalDateTime): LocalDateTime? {
        val from = after.toLocalDate()
        val candidates = if (days == 0) listOfNotNull(date) else (0L..7L).map { from.plusDays(it) }
        return candidates.asSequence().flatMap { timesOn(it) }.firstOrNull { it.isAfter(after) }
    }

    fun timeText(): String =
        if (everyMinutes > 0) "${clock(start)} – ${clock(end)}" else clock(start)

    fun repeatText(): String {
        val which = when (days) {
            0 -> date?.let { "Once, ${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)}" } ?: "Once"
            EVERY_DAY -> "Every day"
            WEEKDAYS -> "Mon – Fri"
            WEEKENDS -> "Sat, Sun"
            else -> DayOfWeek.entries.filter { days and it.bit() != 0 }
                .joinToString { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }
        }
        if (everyMinutes == 0) return which
        val step = when {
            everyMinutes == 60 -> "Every hour"
            everyMinutes % 60 == 0 -> "Every ${everyMinutes / 60} hours"
            else -> "Every $everyMinutes min"
        }
        return if (days == EVERY_DAY) step else "$step · $which"
    }
}

fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

/** Quiet hours are 22:30 to 07:00. Urgent reminders ignore them. */
fun isQuiet(time: LocalTime) = time >= LocalTime.of(22, 30) || time < LocalTime.of(7, 0)
