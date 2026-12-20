package site.shoyabsiddique.wristplanner.rules

/** A timed calendar event that has not been declined. */
data class Meeting(val id: Long, val begin: Long, val title: String, val place: String = "", val end: Long = begin) {
    /** Marks one occurrence as told, so a repeating or moved meeting is told again. */
    val key get() = "$id@$begin"
}

private const val LATE_MS = 60_000L

/** Meetings to tell about now: their notice time has come, they have not started and were not told. */
fun dueMeetings(meetings: List<Meeting>, now: Long, lead: Long, told: Set<String>): List<Meeting> =
    meetings.filter { it.begin - lead <= now && now < it.begin + LATE_MS && it.key !in told }.sortedBy { it.begin }

/** When to look again: the next notice still to come, or null when there is none. */
fun nextNotice(meetings: List<Meeting>, now: Long, lead: Long): Long? =
    meetings.map { it.begin - lead }.filter { it > now }.minOrNull()

fun meetingText(meeting: Meeting, now: Long, time: String): String {
    val minutes = (meeting.begin - now + 59_999) / 60_000
    val start = if (minutes <= 0) "Now" else "In $minutes min"
    val place = meeting.place.takeIf { it.isNotBlank() && !it.startsWith("http") }
    return listOfNotNull("$start: ${meeting.title.ifBlank { "Meeting" }}", time, place).joinToString(", ").take(100)
}

private const val EARLY_MS = 5 * 60_000L
private const val GAP_MS = 15 * 60_000L

/** A meeting that is ending with another close behind it. [at] is when to say so. */
data class Handover(val at: Long, val current: Meeting, val next: Meeting) {
    val key get() = "next:${current.key}"
}

/** Every meeting followed by one that starts about when it ends, up to a quarter of an hour later. */
fun handovers(meetings: List<Meeting>, lead: Long): List<Handover> = meetings
    // One shorter than the notice would be told before it began.
    .filter { it.end - it.begin > lead }
    .mapNotNull { current ->
        val next = meetings
            .filter { it.id != current.id && it.begin > current.begin && it.begin >= current.end - EARLY_MS && it.begin <= current.end + GAP_MS }
            .minByOrNull { it.begin }
        next?.let { Handover(current.end - lead, current, it) }
    }

fun handoverText(handover: Handover, now: Long, nextTime: String): String {
    val minutes = ((handover.current.end - now + 59_999) / 60_000).coerceAtLeast(0)
    return "$minutes min left, next: ${handover.next.title.ifBlank { "Meeting" }} at $nextTime".take(100)
}

/** The day in one line. [today] holds the day's meetings and [firstTime] is when the first starts. */
fun agendaText(today: List<Meeting>, firstTime: String): String {
    val first = today.minByOrNull { it.begin } ?: return "No meetings today"
    val count = if (today.size == 1) "1 meeting today, at" else "${today.size} meetings today, first at"
    return "$count $firstTime: ${first.title.ifBlank { "Meeting" }}".take(100)
}
