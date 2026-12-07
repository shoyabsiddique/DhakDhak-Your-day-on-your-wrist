package site.shoyabsiddique.wristplanner.reminders

import java.time.DayOfWeek
import java.time.LocalDateTime

/** What was understood from a typed sentence. [reminder] is null until a time is known. */
data class Parsed(val title: String, val reminder: Reminder?, val urgent: Boolean)

private const val TIME = """(noon|midnight|\d{1,2}(?:[:.]\d{2})?(?:\s*[ap]\.?m\.?)?)"""
private val RANGE = Regex("""\b(?:from|between)\s+$TIME\s*(?:to|and|till|until|-)\s*$TIME""")
private val AT = Regex("""\b(?:at|@)\s*$TIME""")
private val BARE = Regex("""\b(noon|midnight|\d{1,2}[:.]\d{2}(?:\s*[ap]\.?m\.?)?|\d{1,2}\s*[ap]\.?m\.?)""")
private val EVERY = Regex("""\bevery\s+(\d+\s+)?(hours?|hrs?|minutes?|mins?)\b""")
private val IN = Regex("""\bin\s+(\d+)\s+(hours?|hrs?|minutes?|mins?)\b""")
private val URGENT = Regex("""\b(urgent(ly)?|important)\b""")
private const val DAY = "(?:mon|tue|tues|wed|thu|thur|thurs|fri|sat|sun)(?:day|sday|nesday|rsday|urday)?s?"
private val DAY_LIST = Regex("""\b(?:(?:every|on)\s+)?$DAY(?:\s*(?:,|and|&)\s*$DAY)*\b""")
private val SINGLE_DAY = Regex("""\b$DAY\b""")
private val DAILY = Regex("""\b(every\s*day|daily|every\s+(morning|evening|night))\b""")
private val WEEKDAY = Regex("""\b((every|on)\s+)?(weekdays?)\b""")
private val WEEKEND = Regex("""\b((every|on)\s+)?(weekends?)\b""")
private val RELATIVE_DAY = Regex("""\b(today|tonight|tomorrow)\b""")

/** Minutes after midnight, or null. Without am/pm, 1 to 6 means the afternoon. */
private fun minutes(text: String): Int? {
    if (text == "noon") return 12 * 60
    if (text == "midnight") return 0
    val match = Regex("""(\d{1,2})(?:[:.](\d{2}))?\s*(?:([ap])\.?m\.?)?""").matchEntire(text) ?: return null
    val (hourText, minuteText, half) = match.destructured
    var hour = hourText.toInt()
    val minute = minuteText.ifEmpty { "0" }.toInt()
    if (minute > 59 || hour > 23 || (half.isNotEmpty() && hour !in 1..12)) return null
    when {
        half == "a" -> hour %= 12
        half == "p" -> hour = hour % 12 + 12
        hour in 1..6 && !hourText.startsWith("0") -> hour += 12
    }
    return hour * 60 + minute
}

fun parseReminder(input: String, now: LocalDateTime): Parsed {
    // Matched phrases are blanked out, and what is left becomes the title.
    var rest = " ${input.trim()} "
    fun take(pattern: Regex): MatchResult? {
        val match = pattern.find(rest.lowercase()) ?: return null
        rest = rest.replaceRange(match.range, " ".repeat(match.value.length))
        return match
    }
    fun span(count: String, unit: String) = count.trim().ifEmpty { "1" }.toInt() * if (unit.startsWith("h")) 60 else 1

    val urgent = take(URGENT) != null
    var start: Int? = null
    var end: Int? = null
    var every = 0
    var days = 0
    var date = now.toLocalDate()
    var dated = false

    take(IN)?.let {
        val later = now.plusMinutes(span(it.groupValues[1], it.groupValues[2]).toLong())
        start = later.hour * 60 + later.minute
        date = later.toLocalDate()
        dated = true
    }
    take(EVERY)?.let {
        every = span(it.groupValues[1], it.groupValues[2])
        days = EVERY_DAY
    }
    take(RANGE)?.let {
        start = minutes(it.groupValues[1])
        end = minutes(it.groupValues[2])
        // "from 9 to 6" ends in the evening.
        val from = start
        val to = end
        if (from != null && to != null && to <= from && to + 12 * 60 < 24 * 60) end = to + 12 * 60
    }
    if (start == null) start = (take(AT) ?: take(BARE))?.let { minutes(it.groupValues[1]) }

    if (take(DAILY) != null) days = EVERY_DAY
    if (take(WEEKDAY) != null) days = WEEKDAYS
    if (take(WEEKEND) != null) days = WEEKENDS
    take(DAY_LIST)?.let { match ->
        days = SINGLE_DAY.findAll(match.value).fold(0) { mask, day ->
            mask or DayOfWeek.entries.first { it.name.lowercase().startsWith(day.value.take(3)) }.bit()
        }
    }
    take(RELATIVE_DAY)?.let {
        if (it.value == "tomorrow") date = date.plusDays(1)
        dated = true
    }

    // A repeating interval with no range covers the waking day.
    if (every > 0 && start == null) {
        start = 9 * 60
        end = 18 * 60
    } else if (every > 0 && end == null) {
        end = maxOf(18 * 60, start!!)
    }

    val title = rest.replace(Regex("""\bremind me( to)?\b""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s+"""), " ")
        .trim(' ', ',', '.', '-', ':', ';')
        .replaceFirstChar(Char::uppercase)

    val from = start ?: return Parsed(title, null, urgent)
    // A one-off time that has already gone by today means tomorrow.
    if (days == 0 && !dated && from <= now.hour * 60 + now.minute) date = date.plusDays(1)
    val reminder = Reminder(
        title = title,
        start = from,
        end = end ?: from,
        everyMinutes = every,
        days = days,
        date = if (days == 0) date else null,
        urgent = urgent,
    )
    return Parsed(title, reminder, urgent)
}
