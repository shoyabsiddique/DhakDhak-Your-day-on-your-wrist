package site.shoyabsiddique.wristplanner.watch

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.Sleep
import site.shoyabsiddique.wristplanner.workout.WorkoutProtocol
import site.shoyabsiddique.wristplanner.reminders.Kind
import site.shoyabsiddique.wristplanner.reminders.millis
import site.shoyabsiddique.wristplanner.rules.CustomRules
import site.shoyabsiddique.wristplanner.rules.When
import site.shoyabsiddique.wristplanner.rules.Rules
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Everything the app asks of the watch. */
private const val WORKOUT_LIST_WAIT = 8_000L
private const val WORKOUT_PUSH_WAIT = 12_000L
private const val WORKOUT_ASK_WAIT = 20_000L

object Watch {
    private lateinit var context: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var client: WatchClient
        private set

    /** The reading in progress, if any. */
    val measuring = MutableStateFlow<Metric?>(null)

    /** Why the last reading failed, if it did. */
    val problem = MutableStateFlow<String?>(null)

    /** One delivery at a time: reminders and rules can come due together. */
    private val delivering = Mutex()
    private var ringtone: Ringtone? = null
    private var alarmVolume = 0
    private var ringStop: Job? = null

    fun init(app: Context) {
        context = app
        client = WatchClient(app, scope)
        client.onReady = {
            restore()
            sync()
        }
        CustomRules.init(app)
        scope.launch { client.replies.collect { Protocol.parse(it)?.let(::onReply) } }
        Rules.start(app, scope)
    }

    /** Puts back what the watch loses when it powers off. */
    private suspend fun restore() {
        if (Store.restoreTime) client.send(Protocol.time(LocalDateTime.now()))
        pushAlarm()
        sendVolume()
    }

    /** Keeps the watch's own alarm on the next Alarm reminder, so it rings without the phone. */
    suspend fun pushAlarm() {
        if (!client.connected.value) return
        val next = if (!Store.restoreAlarms) null else Store.reminders()
            .filter { it.enabled && it.kind == Kind.Alarm }
            .mapNotNull { it.next(LocalDateTime.now()) }
            .minOrNull()
        // An untouched slot is left as the user set it.
        if (next == null && !Store.alarmPushed) return
        if (client.send(Protocol.alarm(next))) Store.alarmPushed = next != null
    }

    suspend fun sync() {
        if (!client.connected.value) return
        client.read(BATTERY)?.firstOrNull()?.let { Store.battery = it.toInt() and 0xFF }
        client.read(STEPS)?.let(Protocol::steps)?.let { steps ->
            val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val last = Store.latest(Metric.Steps)
            if (last == null || last.at < today || last.value != steps) Store.record(Metric.Steps, steps)
        }
        importHeartHistory()
        importWorkouts()
        importSleep()
        Store.lastSync = System.currentTimeMillis()
        // On its own, because a rule may ring the watch and wait.
        scope.launch { Rules.afterSync() }
        scope.launch { CustomRules.afterSync() }
    }

    /** Copies in the heart rate readings the watch takes on its own, without its screen. */
    private suspend fun importHeartHistory() = coroutineScope {
        if (measuring.value != null) return@coroutineScope
        val parts = mutableMapOf<Int, List<Int>>()
        // The watch sends the part it is asked for, so each of the four is asked for in turn.
        for (part in 0 until Protocol.HEART_HISTORY_PARTS) {
            if (part in parts) continue
            // Listening starts before the request so the answer is not missed.
            val answer = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(5_000) {
                    client.replies.mapNotNull(Protocol::parse)
                        .filter { it.command == Protocol.CMD_HEART_HISTORY && it.payload.isNotEmpty() }
                        .first {
                            parts[it.payload[0]] = it.payload.drop(1)
                            part in parts
                        }
                }
            }
            if (client.send(Protocol.heartHistory(part))) answer.await() else {
                answer.cancel()
                return@coroutineScope
            }
        }
        val readings = Protocol.heartReadings(parts, LocalDateTime.now())
        Store.recordMissing(Metric.HeartRate, readings.map { (time, value) -> Sample(time.millis(), value) })
    }

    /**
     * Last night, plus the two before it if they are not stored yet. Last night is asked for every
     * time, because it grows while the sleeper is still asleep.
     */
    private suspend fun importSleep() = coroutineScope {
        if (measuring.value != null) return@coroutineScope
        for (nightsAgo in 0..2) {
            val now = LocalDateTime.now()
            if (nightsAgo > 0 && Store.hasNight(now.toLocalDate().minusDays(nightsAgo.toLong()))) continue
            // Past nights are asked for by 3 and 4, and the reply repeats that number first.
            val which = if (nightsAgo == 0) emptyList() else listOf(2 + nightsAgo)
            val command = if (nightsAgo == 0) Protocol.CMD_SLEEP else Protocol.CMD_PAST_SLEEP
            val answer = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(8_000) {
                    client.replies.mapNotNull(Protocol::parse)
                        .first { it.command == command && it.payload.take(which.size) == which }
                }
            }
            if (!client.send(Protocol.frame(command, which.map { it.toByte() }.toByteArray()))) {
                answer.cancel()
                return@coroutineScope
            }
            val bytes = answer.await()?.payload?.drop(which.size) ?: continue
            val marks = Sleep.marks(bytes) ?: continue
            if (Sleep.night(now.toLocalDate(), marks) == null) continue
            Store.saveNight(Sleep.wakeDate(marks, nightsAgo, now), bytes)
        }
    }

    /**
     * Asks for the workout list and keeps any workout not stored yet. The watch also sends each one's
     * details and heart readings on its own, but slowly, so a missing one is asked for by its slot.
     * Returns how many new workouts were saved.
     */
    suspend fun importWorkouts(): Int = coroutineScope {
        if (measuring.value != null) return@coroutineScope 0
        val infos = mutableMapOf<Int, WorkoutProtocol.Info>()
        val hearts = mutableMapOf<Int, MutableMap<Int, List<Int>>>()
        var entries: List<WorkoutProtocol.Entry>? = null
        val listener = launch(start = CoroutineStart.UNDISPATCHED) {
            client.replies.mapNotNull(Protocol::parse).filter { it.command == WorkoutProtocol.COMMAND }.collect { reply ->
                WorkoutProtocol.list(reply.payload)?.let { entries = it }
                WorkoutProtocol.info(reply.payload)?.let { infos[it.id] = it }
                WorkoutProtocol.heart(reply.payload)?.let { page ->
                    hearts.getOrPut(page.id) { mutableMapOf() }[page.page] = page.values
                    // A long workout comes in pages; the reply names the offset to ask for next.
                    if (!page.last) launch { client.send(Protocol.frame(WorkoutProtocol.COMMAND, WorkoutProtocol.heartRequest(page.id, page.page))) }
                }
            }
        }
        try {
            if (!client.send(Protocol.frame(WorkoutProtocol.COMMAND, WorkoutProtocol.listRequest()))) return@coroutineScope 0
            withTimeoutOrNull(WORKOUT_LIST_WAIT) { while (entries == null) delay(200) } ?: return@coroutineScope 0
            val wanted = entries.orEmpty().filter { !Store.hasWorkout(WorkoutProtocol.realMillis(it.rawStart)) }
            // Most of the time the watch has already sent these; only ask for what is still missing.
            withTimeoutOrNull(WORKOUT_PUSH_WAIT) {
                while (wanted.any { it.id !in infos || hearts[it.id]?.get(0xFFFF) == null }) delay(300)
            }
            for (entry in wanted.filter { it.id !in infos }) {
                client.send(Protocol.frame(WorkoutProtocol.COMMAND, WorkoutProtocol.infoRequest(entry.id)))
                withTimeoutOrNull(WORKOUT_ASK_WAIT) { while (entry.id !in infos) delay(300) }
            }
            var saved = 0
            wanted.forEach { entry ->
                val info = infos[entry.id]?.takeIf { it.rawStart == entry.rawStart } ?: return@forEach
                // Pages of a long workout are numbered; the last is 0xFFFF. Only the last page is needed for short ones.
                val pages = hearts[entry.id].orEmpty().toSortedMap { a, b -> (if (a == 0xFFFF) Int.MAX_VALUE else a).compareTo(if (b == 0xFFFF) Int.MAX_VALUE else b) }
                Store.saveWorkout(WorkoutProtocol.workout(info, pages.values.flatten()))
                saved++
            }
            saved
        } finally {
            listener.cancel()
        }
    }

    fun syncNow() = scope.launch {
        restore()
        sync()
    }

    fun refreshAlarm() = scope.launch { pushAlarm() }

    fun find() = scope.launch { client.send(Protocol.findWatch()) }

    /**
     * The text always goes first: a message sent while the watch is ringing is lost or garbled.
     * Urgent reminders ring once the text has had time to arrive.
     */
    suspend fun deliver(text: String, urgent: Boolean): Boolean = delivering.withLock {
        // The watch drops messages while it is taking a reading, so wait for it to finish.
        if (measuring.value != null) {
            withTimeoutOrNull(90_000) { measuring.first { it == null } }
            delay(3_000)
        }
        val sent = client.send(Protocol.message(text))
        if (urgent && sent) {
            delay(1_500)
            client.send(Protocol.findWatch())
            // Anything sent while it rings would be lost, so the next reminder waits.
            delay(15_000)
        }
        sent
    }

    fun restOver() = buzz("Rest over. Next set")
    fun buzz(text: String) = scope.launch { client.send(Protocol.message(text)) }
    fun sendTest() = scope.launch { client.send(Protocol.message("DhakDhak is connected")) }

    fun measure(metric: Metric) = scope.launch {
        if (measuring.value != null || !client.connected.value) return@launch
        val command = if (metric == Metric.HeartRate) Protocol.CMD_HEART_RATE else Protocol.CMD_SPO2
        val range = if (metric == Metric.HeartRate) 30..240 else 60..100
        measuring.value = metric
        problem.value = null
        client.liveHeartRate.value = 0
        try {
            fun reading(data: ByteArray) = Protocol.parse(data)
                ?.takeIf { it.command == command }
                ?.payload?.firstOrNull()
                ?.takeIf { it in range }
            // Listening starts before the command so a quick reply is not missed.
            // Replies outside the range (such as "still measuring") are waited past.
            val answer = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(75_000) { client.replies.mapNotNull(::reading).first() }
            }
            if (!client.send(Protocol.measure(command, start = true))) {
                answer.cancel()
                problem.value = "Could not reach the watch."
                return@launch
            }
            val value = answer.await()
                ?: client.liveHeartRate.value.takeIf { metric == Metric.HeartRate && it in range }
            client.send(Protocol.measure(command, start = false))
            if (value != null) {
                Store.record(metric, value)
                // On its own, so a rule that asked for this reading does not wait on itself.
                scope.launch {
                    if (metric == Metric.HeartRate) CustomRules.heartReading(value, System.currentTimeMillis())
                    else CustomRules.oxygenReading(value)
                }
            } else problem.value = "No reading. Wear the watch snugly and keep still."
        } finally {
            measuring.value = null
        }
    }

    private fun onReply(reply: Protocol.Reply) {
        val value = reply.payload.firstOrNull() ?: return
        val audio = context.getSystemService(AudioManager::class.java)
        when (reply.command) {
            // A rule on this button takes the place of the phone ringing.
            Protocol.CMD_FIND_PHONE -> if (value != 0) stopRinging() else if (!CustomRules.fire(When.FindPhone)) startRinging()
            Protocol.CMD_MEDIA -> if (!remote(value)) when (value) {
                Protocol.MEDIA_PREVIOUS -> press(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                Protocol.MEDIA_NEXT -> press(audio, KeyEvent.KEYCODE_MEDIA_NEXT)
                Protocol.MEDIA_PLAY_PAUSE -> press(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                Protocol.MEDIA_VOLUME_UP, Protocol.MEDIA_VOLUME_DOWN -> {
                    val direction =
                        if (value == Protocol.MEDIA_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
                    scope.launch { sendVolume() }
                }
            }
        }
    }

    /** True when the button ran a rule instead of controlling music. */
    private fun remote(button: Int): Boolean {
        val on = when (button) {
            Protocol.MEDIA_NEXT -> When.RemoteNext
            Protocol.MEDIA_PREVIOUS -> When.RemotePrevious
            Protocol.MEDIA_PLAY_PAUSE -> When.RemotePlay
            else -> return false
        }
        return CustomRules.remoteMode && CustomRules.fire(on)
    }

    private suspend fun sendVolume() {
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        client.send(Protocol.volume(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 16 / max))
    }

    private fun press(audio: AudioManager, key: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }

    @Synchronized
    private fun startRinging() {
        if (ringtone != null) return
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val tone = RingtoneManager.getRingtone(context, sound) ?: return
        val audio = context.getSystemService(AudioManager::class.java)
        alarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        tone.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        tone.play()
        ringtone = tone
        ringStop = scope.launch {
            delay(30_000)
            stopRinging()
        }
    }

    @Synchronized
    private fun stopRinging() {
        val tone = ringtone ?: return
        tone.stop()
        ringtone = null
        ringStop?.cancel()
        context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, alarmVolume, 0)
    }
}
