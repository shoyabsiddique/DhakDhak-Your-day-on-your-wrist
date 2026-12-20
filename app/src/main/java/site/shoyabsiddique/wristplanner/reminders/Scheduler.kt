package site.shoyabsiddique.wristplanner.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import site.shoyabsiddique.wristplanner.CHANNEL_QUIET
import site.shoyabsiddique.wristplanner.CHANNEL_REMINDERS
import site.shoyabsiddique.wristplanner.MainActivity
import site.shoyabsiddique.wristplanner.R
import site.shoyabsiddique.wristplanner.data.Mark
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.rules.CustomRules
import site.shoyabsiddique.wristplanner.rules.When
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.watch.WatchService
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

private const val STALE_MS = 10 * 60_000L
private const val SNOOZE_MS = 10 * 60_000L

fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun localTime(millis: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

/** One occurrence: [at] identifies it, [shownAt] is later when it was snoozed. */
data class Entry(val reminder: Reminder, val at: Long, val shownAt: Long)

/** Occurrences with a shown time in [from, to) that are not done or skipped. */
fun entries(from: Long, to: Long): List<Entry> {
    val reminders = Store.reminders().filter { it.enabled }
    val marks = Store.marks(from - 24 * 3_600_000L)
    val marked = marks.map { it.reminderId to it.at }.toSet()
    val days = generateSequence(localTime(from).toLocalDate()) { it.plusDays(1) }
        .takeWhile { it <= localTime(to).toLocalDate() }
        .toList()
    val planned = reminders.flatMap { reminder ->
        days.flatMap { reminder.timesOn(it) }
            .map { Entry(reminder, it.millis(), it.millis()) }
            .filter { (reminder.id to it.at) !in marked }
    }
    val snoozed = marks.filter { it.status == "snooze" }.mapNotNull { mark ->
        reminders.find { it.id == mark.reminderId }?.let { Entry(it, mark.at, mark.until) }
    }
    return (planned + snoozed).filter { it.shownAt >= from && it.shownAt < to }.sortedBy { it.shownAt }
}

object Scheduler {
    fun done(context: Context, entry: Entry) = mark(context, entry, "done", 0)

    fun skip(context: Context, entry: Entry) = mark(context, entry, "skip", 0)

    fun snooze(context: Context, entry: Entry) =
        mark(context, entry, "snooze", maxOf(System.currentTimeMillis(), entry.shownAt) + SNOOZE_MS)

    private fun mark(context: Context, entry: Entry, status: String, until: Long) {
        Store.mark(Mark(entry.reminder.id, entry.at, status, until))
        context.getSystemService(NotificationManager::class.java).cancel(entry.reminder.id.toInt())
        schedule(context)
        if (status == "done") CustomRules.fire(When.ReminderDone)
    }

    /** Call after reminders change, so a time that has already passed does not fire now. */
    fun edited(context: Context) {
        Store.handledUntil = System.currentTimeMillis()
        schedule(context)
        Watch.refreshAlarm()
    }

    /** Sets one system alarm for the earliest thing still to come. */
    fun schedule(context: Context) {
        val after = maxOf(System.currentTimeMillis(), Store.handledUntil)
        val next = entries(after + 1, after + 8 * 86_400_000L).firstOrNull()?.shownAt
            // A one-off further than a week away.
            ?: Store.reminders().filter { it.enabled }.mapNotNull { it.next(localTime(after))?.millis() }.minOrNull()
        val alarms = context.getSystemService(AlarmManager::class.java)
        val fire = PendingIntent.getBroadcast(
            context, 0, Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (next == null) {
            alarms.cancel(fire)
        } else if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            // The alarm-clock kind is never postponed; the phone held back an ordinary exact alarm by 24 s.
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(next, open), fire)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, fire)
        }
    }

    /** Delivers whatever has just come due, then plans the next one. */
    fun fire(context: Context) {
        val now = System.currentTimeMillis()
        // If the clock was moved back, do not stay silent until it catches up.
        val handled = minOf(Store.handledUntil, now)
        val due = entries(maxOf(handled, now - STALE_MS) + 1, now + 1)
        Store.handledUntil = now

        val forWatch = due.filterNot {
            Store.quietHours && !it.reminder.urgent && isQuiet(localTime(it.shownAt).toLocalTime())
        }
        val sending = Store.address != null && WatchService.start(context, forWatch.map { it.reminder })
        // The service shows the phone notification itself if the watch does not take a reminder.
        due.filter { !sending || it !in forWatch || Store.phoneToo }
            .forEach { notify(context, it.reminder, quiet = it !in forWatch) }
        schedule(context)
        Watch.refreshAlarm()
    }

    fun notify(context: Context, reminder: Reminder, quiet: Boolean = false) {
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, if (quiet) CHANNEL_QUIET else CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(reminder.title)
            .setContentText(if (reminder.urgent) "Urgent reminder" else reminder.kind.label)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(reminder.id.toInt(), notification)
    }
}

/** Fired by our alarm, and again after a restart, update or clock change, which all lose alarms. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WatchService.start(context)
        Scheduler.fire(context)
    }
}
