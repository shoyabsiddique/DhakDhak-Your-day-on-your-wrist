package site.shoyabsiddique.wristplanner.rules

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.CalendarContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import site.shoyabsiddique.wristplanner.CHANNEL_REMINDERS
import site.shoyabsiddique.wristplanner.MainActivity
import site.shoyabsiddique.wristplanner.R
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.SleepStats
import site.shoyabsiddique.wristplanner.reminders.entries
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.watch.Protocol
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.watch.WatchService
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MINUTE = 60_000L
private const val MOST_HISTORY = 20

/** Keeps the user's custom rules and runs them when their trigger happens. */
object CustomRules {
    private lateinit var context: Context
    private lateinit var vault: Vault
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = mutableSetOf<Int>()
    private var torchOn = false

    /** Goes up on every change, so screens know to read again. */
    val revision = MutableStateFlow(0)

    fun init(app: Context) {
        context = app
        vault = Vault(app)
        val camera = app.getSystemService(CameraManager::class.java)
        camera.registerTorchCallback(
            object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, enabled: Boolean) {
                    torchOn = enabled
                }
            },
            Handler(Looper.getMainLooper()),
        )
        scope.launch { schedule() }
    }

    fun all(): List<CustomRule> = vault.read("rules")?.let(Engine::decode).orEmpty()

    @Synchronized
    fun put(rule: CustomRule) {
        val rules = all()
        val next = if (rules.any { it.id == rule.id }) rules.map { if (it.id == rule.id) rule else it } else rules + rule
        vault.write("rules", Engine.encode(next))
        // Its time is worked out afresh.
        vault.prefs.edit().remove("next.${rule.id}").apply()
        changed()
        schedule()
    }

    @Synchronized
    fun remove(id: Int) {
        vault.write("rules", Engine.encode(all().filterNot { it.id == id }))
        vault.prefs.edit().remove("next.$id").remove("last.$id").remove("history.$id").apply()
        changed()
        schedule()
    }

    /** While on, the watch's music buttons run rules that ask for them instead of controlling music. */
    var remoteMode: Boolean
        get() = vault.prefs.getBoolean("remote", false)
        set(value) {
            vault.prefs.edit().putBoolean("remote", value).apply()
            changed()
        }

    fun history(id: Int): List<String> = vault.read("history.$id")?.split('\n').orEmpty()

    private fun changed() = revision.update { it + 1 }

    /**
     * Runs every enabled rule waiting for [on] whose number passes [matches].
     * True when at least one was started, so the caller can skip what it would otherwise do.
     */
    fun fire(on: When, matches: (CustomRule) -> Boolean = { true }): Boolean {
        val now = System.currentTimeMillis()
        val ready = all().filter { it.enabled && it.on == on && it.steps.isNotEmpty() && matches(it) && blocked(it, now) == null }
        ready.forEach { rule -> scope.launch { run(rule, test = false) } }
        return ready.isNotEmpty()
    }

    private fun blocked(rule: CustomRule, now: Long): Condition? = Engine.blocking(
        rule.conditions, LocalDateTime.now(), Watch.client.connected.value, Store.battery,
        inMeeting = Condition.NotInMeeting in rule.conditions && inMeeting(now),
        lastRun = vault.prefs.getLong("last.${rule.id}", 0), nowMillis = now,
    )

    private fun inMeeting(now: Long): Boolean {
        if (!Rules.mayReadCalendar(context)) return false
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now)
            ContentUris.appendId(it, now + 1)
        }.build()
        val columns = arrayOf(CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.SELF_ATTENDEE_STATUS)
        return context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
            generateSequence { if (cursor.moveToNext()) cursor else null }.any {
                it.getInt(0) == 0 && it.getInt(1) != CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED
            }
        } ?: false
    }

    /** Runs a rule asked for by name, whatever its trigger. */
    fun start(rule: CustomRule) {
        scope.launch { run(rule, test = false) }
    }

    /** Runs a rule's steps in order, stopping at the first that fails. A [test] ignores conditions. */
    suspend fun run(rule: CustomRule, test: Boolean) {
        synchronized(running) { if (!running.add(rule.id)) return }
        val waits = rule.steps.filter { it.kind == Kind.Wait }.sumOf { it.minutes }
        val awake = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wristplanner:rule")
        awake.acquire((waits + 5) * MINUTE)
        var result = "Done"
        var reply = ""
        try {
            if (!test) vault.prefs.edit().putLong("last.${rule.id}", System.currentTimeMillis()).apply()
            for ((index, step) in rule.steps.withIndex()) {
                val values = values(reply)
                val problem: String? = when (step.kind) {
                    Kind.CallApi -> call(step, values).let { (answer, failed) ->
                        if (answer != null) reply = answer
                        failed
                    }
                    Kind.ShowText -> {
                        val text = Engine.fill(step.text, values).take(100)
                        if (text.isBlank()) "nothing to show"
                        else if (Watch.deliver(text, urgent = false)) null else "watch not reached"
                    }
                    Kind.Ring -> if (Watch.client.send(Protocol.findWatch())) null else "watch not reached"
                    Kind.NotifyPhone -> {
                        notifyPhone(rule, Engine.fill(step.text, values))
                        null
                    }
                    Kind.Measure -> if (Watch.client.connected.value) {
                        Watch.measure(Metric.HeartRate).join()
                        Watch.problem.value
                    } else "watch not reached"
                    Kind.Torch -> torch()
                    Kind.Wait -> {
                        delay(step.minutes.coerceIn(1, 60) * MINUTE)
                        null
                    }
                }
                if (problem != null) {
                    result = "Stopped at step ${index + 1}: $problem"
                    break
                }
            }
            if (result == "Done" && reply.isNotEmpty()) result = "Done · reply ${reply.take(80)}"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A rule must never take the app down; what went wrong is kept in its history.
            result = "Failed: ${e.javaClass.simpleName}"
        } finally {
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH))
            val line = "$stamp · ${if (test) "Test · " else ""}${result.replace('\n', ' ')}"
            synchronized(this) { vault.write("history.${rule.id}", (listOf(line) + history(rule.id)).take(MOST_HISTORY).joinToString("\n")) }
            synchronized(running) { running.remove(rule.id) }
            if (awake.isHeld) awake.release()
            changed()
        }
    }

    /** The reply to keep, and why the step failed. */
    private suspend fun call(step: Step, values: Map<String, String>): Pair<String?, String?> {
        val url = Engine.fill(step.url, values, Engine::forUrl)
        Engine.refused(url)?.let { return null to it }
        val json = step.body.trimStart().let { it.startsWith("{") || it.startsWith("[") }
        val body = Engine.fill(step.body, values, if (json) Engine::forJson else { value -> value })
        val headers = Engine.headers(step.headers).map { (name, value) -> name to Engine.forHeader(Engine.fill(value, values)) }
        val answer = try {
            withContext(Dispatchers.IO) { Http.send(step.method, url, headers, body) }
        } catch (e: IOException) {
            return null to "could not reach the address"
        }
        if (answer.code !in 200..299) return null to "the server answered ${answer.code}"
        if (step.replyPath.isBlank()) return answer.body.trim().take(100) to null
        val field = Engine.pick(answer.body, step.replyPath) ?: return null to "the reply has no field ${step.replyPath}"
        return field.take(100) to null
    }

    private fun values(reply: String): Map<String, String> {
        val today = LocalDate.now().atStartOfDay().millis()
        val nights = Store.nights()
        val night = nights.firstOrNull { SleepStats.isFullNight(it) }
        val score = night?.let {
            val summary = SleepStats.summary(it, SleepStats.inBedFor(it, Store.inBedTimes))
            SleepStats.score(it, summary, Store.sleepGoal).total
        }
        val now = LocalDateTime.now()
        return mapOf(
            "heart_rate" to (Store.latest(Metric.HeartRate)?.value?.toString() ?: "-"),
            "steps" to (Store.latest(Metric.Steps)?.takeIf { it.at >= today }?.value ?: 0).toString(),
            "sleep_score" to (score?.toString() ?: "-"),
            "sleep_hours" to (night?.let { "${it.asleep / 60}h ${it.asleep % 60}m" } ?: "-"),
            "battery" to Store.battery.let { if (it < 0) "-" else it.toString() },
            "time" to "%02d:%02d".format(now.hour, now.minute),
            "reply" to reply,
        )
    }

    private fun torch(): String? = try {
        val camera = context.getSystemService(CameraManager::class.java)
        val id = camera.cameraIdList.firstOrNull {
            camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id == null) "this phone has no torch" else {
            camera.setTorchMode(id, !torchOn)
            null
        }
    } catch (e: android.hardware.camera2.CameraAccessException) {
        "the camera is in use"
    }

    private fun notifyPhone(rule: CustomRule, text: String) {
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(rule.name.ifEmpty { "Rule" })
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Well below the ids used by reminders and the built-in rules.
        context.getSystemService(NotificationManager::class.java).notify(-200_000 - rule.id, notification)
    }

    /** Looks for things that have happened since the last look. Called after each sync with the watch. */
    fun afterSync() {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val prefs = vault.prefs

        val heart = Store.latest(Metric.HeartRate)
        if (heart != null && now - heart.at < 20 * MINUTE) heartReading(heart.value, heart.at)

        val steps = Store.latest(Metric.Steps)?.takeIf { it.at >= today.atStartOfDay().millis() }?.value ?: 0
        if (steps >= Store.stepGoal && prefs.getLong("goalDay", 0) != today.toEpochDay()) {
            prefs.edit().putLong("goalDay", today.toEpochDay()).apply()
            fire(When.StepGoal)
        }

        // A night is announced once, after it has stopped growing.
        Store.nights().firstOrNull { SleepStats.isFullNight(it) }?.let { night ->
            val finished = now - night.wake.millis() > 30 * MINUTE && night.date >= today.minusDays(1)
            if (finished && prefs.getLong("night", 0) != night.date.toEpochDay()) {
                prefs.edit().putLong("night", night.date.toEpochDay()).apply()
                fire(When.NightSynced)
            }
        }

        Store.workouts().firstOrNull()?.let { latest ->
            val seen = prefs.getLong("workout", 0)
            if (latest.startedAt > seen) {
                prefs.edit().putLong("workout", latest.startedAt).apply()
                // Old ones arriving for the first time are not announced.
                if (seen > 0 && now - latest.endedAt < 6 * 60 * MINUTE) fire(When.WorkoutDone)
            }
        }

        missed(now)
    }

    /** A reminder still not marked done half an hour after its time counts as missed. */
    private fun missed(now: Long) {
        val until = now - 30 * MINUTE
        val from = maxOf(vault.prefs.getLong("missed", until), now - 3 * 60 * MINUTE)
        vault.prefs.edit().putLong("missed", until).apply()
        if (until > from && entries(from + 1, until + 1).isNotEmpty()) fire(When.ReminderMissed)
    }

    fun heartReading(value: Int, at: Long) {
        if (vault.prefs.getLong("heartAt", 0) >= at) return
        vault.prefs.edit().putLong("heartAt", at).apply()
        val still = !movedSince(at - 10 * MINUTE)
        val now = System.currentTimeMillis()
        fire(When.HeartAbove) {
            still && value > (it.value.toIntOrNull() ?: 100) && now - vault.prefs.getLong("last.${it.id}", 0) >= 10 * MINUTE
        }
    }

    private fun movedSince(from: Long): Boolean {
        val steps = Store.samples(Metric.Steps, LocalDate.now().atStartOfDay().millis())
        val before = steps.lastOrNull { it.at <= from } ?: return false
        return steps.last().value - before.value >= 100
    }

    fun oxygenReading(value: Int) {
        fire(When.SpO2Below) { value < (it.value.toIntOrNull() ?: 92) }
    }

    /** Runs the timed rules that have come due, then sets the alarm for the next one. */
    @Synchronized
    fun schedule() {
        val now = LocalDateTime.now()
        val nowMillis = now.millis()
        var earliest: Long? = null
        all().filter { it.enabled }.forEach { rule ->
            var next = vault.prefs.getLong("next.${rule.id}", 0)
            if (next in 1..nowMillis) {
                // One missed by more than a while, say with the phone off, is let go.
                if (nowMillis - next < 10 * MINUTE) fire(rule.on) { it.id == rule.id }
                next = 0
            }
            if (next == 0L) next = Engine.nextTime(rule.on, rule.value, now)?.millis() ?: return@forEach
            vault.prefs.edit().putLong("next.${rule.id}", next).apply()
            if (earliest == null || next < earliest!!) earliest = next
        }
        val alarms = context.getSystemService(AlarmManager::class.java)
        val tick = PendingIntent.getBroadcast(
            context, 1, Intent(context, RuleTimeReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val at = earliest
        if (at == null) alarms.cancel(tick)
        else if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tick)
        }
    }

    /** After the clock or time zone changes, times are worked out again. */
    fun retime() {
        vault.prefs.edit().apply { vault.prefs.all.keys.filter { it.startsWith("next.") }.forEach { remove(it) } }.apply()
        schedule()
    }
}

/** Fired by the alarm for timed rules, and after restarts, updates and clock changes. */
class RuleTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WatchService.start(context)
        Rules.plan()
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> CustomRules.retime()
            else -> CustomRules.schedule()
        }
    }
}
