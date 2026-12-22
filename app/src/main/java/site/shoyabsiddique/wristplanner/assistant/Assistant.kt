package site.shoyabsiddique.wristplanner.assistant

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.SleepStats
import site.shoyabsiddique.wristplanner.reminders.Scheduler
import site.shoyabsiddique.wristplanner.reminders.entries
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.reminders.parseReminder
import site.shoyabsiddique.wristplanner.rules.CustomRules
import site.shoyabsiddique.wristplanner.rules.Meeting
import site.shoyabsiddique.wristplanner.rules.Rules
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Exchange(val asked: String, val answered: String)

private const val MOST_RECENT = 10
private const val NO_CALENDAR = "I need calendar access. Turn on a meeting rule in the app to allow it."

/** The voice assistant's settings and answers. Its history stays out of backups. */
object Assistant {
    val revision = MutableStateFlow(0)

    /** What the watch hung up before hearing. */
    @Volatile
    var unsaid: String? = null

    private fun prefs(context: Context) = context.getSharedPreferences("assistant", Context.MODE_PRIVATE)

    fun isOn(context: Context) = prefs(context).getBoolean("on", false)

    /** While off, Android does not offer this app for the headset's assistant button at all. */
    fun setOn(context: Context, on: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, AssistantActivity::class.java),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        set(context, "on", on)
    }

    fun showsOnWatch(context: Context) = prefs(context).getBoolean("onWatch", true)

    fun forwards(context: Context) = prefs(context).getBoolean("forward", true)

    fun set(context: Context, name: String, value: Boolean) {
        prefs(context).edit().putBoolean(name, value).apply()
        revision.update { it + 1 }
    }

    fun recent(context: Context): List<Exchange> = prefs(context).getString("recent", null)
        ?.split('\n')?.mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { Exchange(it[0], it[1]) } }
        .orEmpty()

    fun remember(context: Context, exchange: Exchange) {
        fun flat(text: String) = text.replace('\n', ' ').replace('\t', ' ')
        val all = (listOf(exchange) + recent(context)).take(MOST_RECENT)
        prefs(context).edit().putString("recent", all.joinToString("\n") { "${flat(it.asked)}\t${flat(it.answered)}" }).apply()
        revision.update { it + 1 }
    }

    private fun askable() = CustomRules.all().filter { it.enabled && it.steps.isNotEmpty() }

    /** Whether the app has an answer of its own. */
    fun understands(said: String): Boolean = command(said, askable().map { it.id to it.name }) != Command.Unknown

    /** Does what was asked and returns the sentence to say back. */
    fun answer(context: Context, said: String): String {
        val rules = askable()
        return when (val asked = command(said, rules.map { it.id to it.name })) {
            Command.NextMeeting -> nextMeeting(context)
            Command.Agenda -> agenda(context)
            Command.Sleep -> sleep()
            Command.HeartRate -> heart()
            Command.Steps -> {
                val today = LocalDate.now().atStartOfDay().millis()
                val steps = Store.latest(Metric.Steps)?.takeIf { it.at >= today }?.value ?: 0
                "$steps steps today, out of ${Store.stepGoal}."
            }
            Command.Battery -> Store.battery.let { if (it < 0) "I don't know the watch battery yet." else "The watch is at $it percent." }
            Command.Time -> "It is ${clock(LocalDateTime.now())}."
            is Command.Remind -> remind(context, asked.sentence)
            is Command.Rule -> {
                val rule = rules.first { it.id == asked.id }
                CustomRules.start(rule)
                "Running ${rule.name}."
            }
            Command.Continue -> unsaid ?: "There is nothing more to say."
            Command.Unknown -> "I can tell you about meetings, sleep, heart rate, steps and reminders, or run a rule by its name."
        }
    }

    private fun clock(time: LocalDateTime) = time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))

    private fun day(date: LocalDate): String = when (date) {
        LocalDate.now() -> "today"
        LocalDate.now().plusDays(1) -> "tomorrow"
        else -> date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH))
    }

    private fun upcoming(context: Context): List<Meeting>? {
        if (!Rules.mayReadCalendar(context)) return null
        val now = System.currentTimeMillis()
        return Rules.meetings(now, now + 36 * 3_600_000L).sortedBy { it.begin }
    }

    private fun nextMeeting(context: Context): String {
        val next = (upcoming(context) ?: return NO_CALENDAR).firstOrNull() ?: return "You have no meetings coming up."
        val time = localTime(next.begin)
        return "Your next meeting is ${next.title.ifBlank { "untitled" }}, ${day(time.toLocalDate())} at ${clock(time)}."
    }

    /** What is left of today: meetings, then reminders. */
    private fun agenda(context: Context): String {
        val now = System.currentTimeMillis()
        val tomorrow = LocalDate.now().plusDays(1).atStartOfDay().millis()
        val meetings = upcoming(context)?.filter { it.begin < tomorrow }
        val reminders = entries(now, tomorrow - 1)
        fun list(count: Int, noun: String, named: List<Pair<String, Long>>) =
            "$count $noun${if (count == 1) "" else "s"}: " +
                named.take(3).joinToString(", ") { "${it.first.ifBlank { "untitled" }} at ${clock(localTime(it.second))}" }
        val parts = listOfNotNull(
            meetings?.takeIf { it.isNotEmpty() }?.let { all -> list(all.size, "meeting", all.map { it.title to it.begin }) },
            reminders.takeIf { it.isNotEmpty() }?.let { all -> list(all.size, "reminder", all.map { it.reminder.title to it.shownAt }) },
        )
        val calendar = if (meetings == null) " I can't see your calendar yet." else ""
        return if (parts.isEmpty()) "Nothing else is scheduled today.$calendar"
        else "Left today, ${parts.joinToString(". And ")}.$calendar"
    }

    private fun sleep(): String {
        val night = Store.nights().firstOrNull { SleepStats.isFullNight(it) } ?: return "I have no sleep recorded yet."
        val summary = SleepStats.summary(night, SleepStats.inBedFor(night, Store.inBedTimes))
        val score = SleepStats.score(night, summary, Store.sleepGoal).total
        val slept = "${night.asleep / 60} hours ${night.asleep % 60} minutes, with a score of $score"
        return if (night.date >= LocalDate.now().minusDays(1)) "You slept $slept."
        else "Your last recorded night was ${day(night.date)}. You slept $slept."
    }

    private fun heart(): String {
        val sample = Store.latest(Metric.HeartRate) ?: return "I have no heart rate reading yet."
        val minutes = (System.currentTimeMillis() - sample.at) / 60_000
        val age = when {
            minutes < 2 -> "just now"
            minutes < 90 -> "$minutes minutes ago"
            else -> "at ${clock(localTime(sample.at))} ${day(localTime(sample.at).toLocalDate())}"
        }
        return "Your heart rate was ${sample.value}, $age."
    }

    private fun remind(context: Context, sentence: String): String {
        val reminder = parseReminder(sentence, LocalDateTime.now()).reminder
            ?: return "Tell me a time too, like remind me to drink water at 5."
        val saved = reminder.copy(title = reminder.title.ifBlank { "Reminder" })
        Store.save(saved)
        Scheduler.edited(context)
        val time = clock(LocalDate.now().atTime(saved.start / 60, saved.start % 60))
        val repeat = if (saved.days == 0) saved.date?.let { day(it) } ?: "today" else "on the days you said,"
        return "Reminder set: ${saved.title}, $repeat at $time."
    }
}
