package site.shoyabsiddique.wristplanner.rules

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.CalendarContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import site.shoyabsiddique.wristplanner.CHANNEL_REMINDERS
import site.shoyabsiddique.wristplanner.MainActivity
import site.shoyabsiddique.wristplanner.R
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.entries
import site.shoyabsiddique.wristplanner.reminders.isQuiet
import site.shoyabsiddique.wristplanner.reminders.localTime
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.watch.Watch
import java.time.LocalDate
import java.time.LocalTime

private const val MINUTE = 60_000L

/** Runs the user's rules. */
object Rules {
    private lateinit var context: Context
    private lateinit var runner: CoroutineScope

    /** When the current connection began, or 0 while disconnected. */
    private var connectedSince = 0L

    fun all(): List<Rule> = Store.rules?.let(Rule::decode) ?: Rule.SUGGESTED

    /** Adds the rule, or replaces the one with the same trigger. */
    fun put(rule: Rule) {
        val rules = all()
        val next = if (rules.any { it.trigger == rule.trigger }) {
            rules.map { if (it.trigger == rule.trigger) rule else it }
        } else {
            rules + rule
        }
        Store.rules = Rule.encode(next)
        if (rule.trigger.needsCalendar) plan()
    }

    fun remove(trigger: Trigger) {
        Store.rules = Rule.encode(all().filterNot { it.trigger == trigger })
        if (trigger.needsCalendar) plan()
    }

    fun active(trigger: Trigger): Rule? = all().find { it.trigger == trigger && it.enabled }

    /** Follows the connection for the rules about the watch coming and going. */
    fun start(app: Context, scope: CoroutineScope) {
        context = app
        runner = scope
        plan()
        scope.launch {
            var seen = false
            Watch.client.connected.collectLatest { connected ->
                if (connected) {
                    seen = true
                    connectedSince = System.currentTimeMillis()
                    // A brief drop, or the app restarting, is not a return worth announcing.
                    if (System.currentTimeMillis() - Store.lastSync > 10 * MINUTE && active(Trigger.Reconnected) != null) {
                        delay(5_000)
                        showNext()
                    }
                } else {
                    connectedSince = 0
                    if (seen) away()
                }
            }
        }
    }

    /** Cancelled by [start] if the watch comes back first. */
    private suspend fun away() {
        val rule = active(Trigger.Disconnected) ?: return
        val awake = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wristplanner:away")
        awake.acquire((rule.number + 1) * MINUTE)
        try {
            delay(rule.number * MINUTE)
            notifyPhone("Watch disconnected", "Out of range, switched off or out of battery for ${rule.number} min.")
        } finally {
            if (awake.isHeld) awake.release()
        }
    }

    /** Called whenever fresh battery and step figures have arrived. */
    suspend fun afterSync() {
        battery()
        sitting()
        meeting()
        plan()
    }

    private suspend fun battery() {
        val rule = active(Trigger.BatteryLow) ?: return
        val level = Store.battery
        if (level < 0) return
        if (level > rule.number) {
            // Armed again once it has been charged.
            if (Store.batteryWarned) Store.batteryWarned = false
            return
        }
        if (Store.batteryWarned) return
        Store.batteryWarned = true
        val text = "Watch battery $level%. Charge soon."
        if (rule.action == Action.NotifyPhone) {
            notifyPhone("Watch battery low", text)
        } else {
            Watch.deliver(text, urgent = !(Store.quietHours && isQuiet(LocalTime.now())))
        }
    }

    private suspend fun sitting() {
        val rule = active(Trigger.Sitting) ?: return
        val now = System.currentTimeMillis()
        val from = now - rule.number * MINUTE
        // Only judged in the daytime, after being connected for the whole stretch.
        if (LocalTime.now().hour !in 9..20 || connectedSince == 0L || connectedSince > from) return
        if (now - Store.lastNudge < rule.number * MINUTE) return
        val today = LocalDate.now().atStartOfDay().millis()
        if (!satSince(Store.samples(Metric.Steps, today), from)) return
        Store.lastNudge = now
        Watch.deliver("Time to stand up and walk", urgent = rule.action == Action.RingWatch)
    }

    /** One notice about the calendar: [key] marks it as told, [text] is made when it is sent. */
    private class Notice(val key: String, val urgent: Boolean, val text: () -> String)

    /** Notices on their way to the watch, so a second look does not send them again. */
    private val sending = mutableSetOf<String>()

    /**
     * Sends the calendar notices whose time has come and sets an alarm for the next one. Run on
     * every sync, calendar change and alarm, so a moved meeting is picked up. A notice counts as
     * told only once the watch has it, so one that could not be sent is tried again.
     */
    @Synchronized
    fun plan() {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val tick = PendingIntent.getBroadcast(
            context, 2, Intent(context, RuleTimeReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val soon = active(Trigger.MeetingSoon)
        val agenda = active(Trigger.MorningAgenda)
        val handover = active(Trigger.NextMeeting)
        if ((soon == null && agenda == null && handover == null) || !mayReadCalendar(context)) return alarms.cancel(tick)

        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        // Reaches back far enough to hold whatever is running and all of today.
        val meetings = meetings(now - 24 * 60 * MINUTE, now + 36 * 60 * MINUTE)
        val told = Store.meetingsTold
        val quiet = Store.quietHours && isQuiet(LocalTime.now())
        val due = mutableListOf<Notice>()
        val later = mutableListOf<Long>()
        fun urgent(rule: Rule) = rule.action == Action.RingWatch && !quiet
        fun clock(millis: Long) = localTime(millis).let { "%02d:%02d".format(it.hour, it.minute) }

        soon?.let { rule ->
            val lead = rule.number * MINUTE
            dueMeetings(meetings, now, lead, told).forEach { meeting ->
                due += Notice(meeting.key, urgent(rule)) { meetingText(meeting, System.currentTimeMillis(), clock(meeting.begin)) }
            }
            nextNotice(meetings, now, lead)?.let { later += it }
        }
        handover?.let { rule ->
            handovers(meetings, rule.number * MINUTE).forEach { pair ->
                if (pair.at > now) later += pair.at
                else if (now < pair.current.end && pair.key !in told) {
                    due += Notice(pair.key, urgent(rule)) { handoverText(pair, System.currentTimeMillis(), clock(pair.next.begin)) }
                }
            }
        }
        agenda?.let { rule ->
            val time = runCatching { LocalTime.parse(rule.value) }.getOrNull() ?: return@let
            val at = today.atTime(time).millis()
            val key = "agenda@${today.toEpochDay()}"
            // Still worth sending a while later, say when the watch is put on after breakfast.
            if (now >= at && now < at + 120 * MINUTE && key !in told) {
                val days = meetings.filter { localTime(it.begin).toLocalDate() == today }
                due += Notice(key, urgent(rule)) { agendaText(days, days.minOfOrNull { it.begin }?.let(::clock).orEmpty()) }
            }
            later += if (at > now) at else today.plusDays(1).atTime(time).millis()
        }

        send(due.filter { sending.add(it.key) })

        val next = later.minOrNull() ?: return alarms.cancel(tick)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, tick)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, tick)
        }
    }

    private fun send(notices: List<Notice>) {
        if (notices.isEmpty()) return
        runner.launch {
            try {
                // After a restart by the alarm the watch may still be connecting.
                withTimeoutOrNull(30_000) { Watch.client.connected.first { it } } ?: return@launch
                notices.forEach {
                    if (Watch.deliver(it.text(), it.urgent)) {
                        Store.meetingsTold = (Store.meetingsTold + it.key).toList().takeLast(100).toSet()
                    }
                }
            } finally {
                synchronized(this@Rules) { sending.removeAll(notices.map { it.key }.toSet()) }
            }
        }
    }

    /** Timed events between [from] and [to] that have not been declined or cancelled. */
    private fun meetings(from: Long, to: Long): List<Meeting> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val columns = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.STATUS,
            CalendarContract.Instances.END,
        )
        return context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val skipped = cursor.getInt(4) != 0 ||
                        cursor.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED ||
                        (!cursor.isNull(6) && cursor.getInt(6) == CalendarContract.Events.STATUS_CANCELED)
                    if (!skipped) {
                        add(
                            Meeting(
                                cursor.getLong(0), cursor.getLong(1), cursor.getString(2).orEmpty(),
                                cursor.getString(3).orEmpty(), end = cursor.getLong(7),
                            ),
                        )
                    }
                }
            }
        }.orEmpty()
    }

    fun mayReadCalendar(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun meeting() {
        val rule = active(Trigger.MeetingEnded) ?: return
        if (!mayReadCalendar(context)) return
        val now = System.currentTimeMillis()
        // Meetings that ended since the last look, but not long ago.
        val since = maxOf(Store.meetingChecked, now - 20 * MINUTE)
        Store.meetingChecked = now
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, since - 1)
            ContentUris.appendId(it, now)
        }.build()
        val columns = arrayOf(
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )
        val ended = context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
            generateSequence { if (cursor.moveToNext()) cursor else null }.any {
                val end = it.getLong(1)
                end > since && end <= now && it.getInt(2) == 0 &&
                    it.getInt(3) != CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED &&
                    end - it.getLong(0) >= rule.number * MINUTE
            }
        } ?: false
        if (ended) Watch.measure(Metric.HeartRate)
    }

    suspend fun showNext() {
        val now = System.currentTimeMillis()
        val next = entries(now, LocalDate.now().plusDays(1).atStartOfDay().millis()).firstOrNull() ?: return
        val time = localTime(next.shownAt)
        Watch.deliver("Next %02d:%02d %s".format(time.hour, time.minute, next.reminder.title), urgent = false)
    }

    private fun notifyPhone(title: String, text: String) {
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Negative ids keep clear of the reminder notifications, which use their own ids.
        context.getSystemService(NotificationManager::class.java).notify(-title.hashCode().and(0xFFFF) - 1, notification)
    }
}
