package site.shoyabsiddique.wristplanner.assistant

import android.annotation.SuppressLint
import android.app.Notification
import android.app.Service
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import site.shoyabsiddique.wristplanner.CHANNEL_LINK
import site.shoyabsiddique.wristplanner.R
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.watch.Watch

private const val QUESTION = "question"
private const val NOTE_ID = 2
private const val RATE = 16_000
private const val SLICE = RATE / 10

private val ENDS = setOf("bye", "goodbye", "bye bye", "stop", "ok bye", "okay bye", "that's all", "thank you", "thanks", "end call")

/**
 * A conversation with the model, held as a call to the watch: it speaks, listens until there is a
 * pause, and speaks again, until the call is ended. A foreground service, so that the microphone
 * stays with the app for as long as the call lasts.
 */
class TalkService : Service() {
    private val scope = MainScope()
    private var talking: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notification.Builder(this, CHANNEL_LINK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Talking with your watch")
            .setOngoing(true)
            .build()
        var types = 0
        if (Build.VERSION.SDK_INT >= 30) {
            types = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        try {
            if (types != 0) startForeground(NOTE_ID, notification, types) else startForeground(NOTE_ID, notification)
        } catch (e: Exception) {
            Log.w("Assistant", "Could not start the conversation", e)
            stopSelf()
            return START_NOT_STICKY
        }
        val question = intent?.getStringExtra(QUESTION)
        val before = talking
        before?.cancel()
        talking = scope.launch {
            before?.join()
            try {
                if (question != null) talk(question)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Assistant", "The conversation failed", e)
            } finally {
                if (talking?.isCancelled != true) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private suspend fun talk(question: String) {
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        val profile = headset(this) ?: return
        var call: AnswerCall? = null
        val voice = Voice(applicationContext)
        val history = mutableListOf<Exchange>()
        fun remember(asked: String, answered: String) {
            history += Exchange(asked, answered)
            Assistant.remember(this, history.last())
        }
        try {
            val watch = profile.connectedDevices.firstOrNull { it.address == Store.address } ?: return
            fun linked() = profile.isAudioConnected(watch) && call?.over == false

            // The first answer is written before the watch rings, so there is no wait on the call.
            val first = Ai.ask(this, question)
            Assistant.unsaid = first
            remember(question, first)
            val rung = AnswerCall.ring(this) ?: return
            call = rung
            rung.sendTo(watch)
            var waited = 0
            while (!linked() && !rung.over && waited < 5_000) {
                delay(100)
                waited += 100
            }
            delay(800)
            if (!linked()) return
            Assistant.unsaid = null
            voice.say(first, ::linked)

            var missed = 0
            while (linked() && Build.VERSION.SDK_INT >= 33) {
                beep()
                val sound = hearTurn(::linked) ?: break
                val said = transcribe(this, sound, RATE)
                if (said == null) {
                    if (++missed >= 2) break
                    voice.say("Sorry, I did not catch that.", ::linked)
                    continue
                }
                missed = 0
                if (said.lowercase().trim(' ', '.', '!') in ENDS) {
                    voice.say("Bye.", ::linked)
                    break
                }
                // "Tell me more" means the model here, not the end of a cut off answer.
                val builtIn = Assistant.understands(said) && command(said) != Command.Continue
                if (builtIn) {
                    val answer = Assistant.answer(this, said)
                    remember(said, answer)
                    voice.say(answer, ::linked)
                } else {
                    coroutineScope {
                        val written = Channel<String>(Channel.UNLIMITED)
                        launch { for (sentence in written) voice.say(sentence, ::linked) }
                        var streamed = false
                        val answer = Ai.ask(this@TalkService, said, history.takeLast(4)) {
                            streamed = true
                            written.trySend(it)
                        }
                        if (!streamed) written.trySend(answer)
                        written.close()
                        remember(said, answer)
                    }
                }
            }
            delay(300)
        } finally {
            call?.end()
            voice.shutdown()
            adapter.closeProfileProxy(BluetoothProfile.HEADSET, profile)
            val last = history.lastOrNull()
            if (last != null && Assistant.showsOnWatch(this)) {
                val app = applicationContext
                after.launch { if (Assistant.showsOnWatch(app)) Watch.deliver(last.answered.take(100), urgent = false) }
            }
        }
    }

    /** Records until the speaker pauses. Null when nothing is said or the call ends. */
    @SuppressLint("MissingPermission")
    private suspend fun hearTurn(linked: () -> Boolean): ShortArray? = withContext(Dispatchers.IO) {
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, SLICE * 8,
        )
        val pause = Pause()
        val heard = mutableListOf<ShortArray>()
        var state = Pause.State.WAITING
        var loudest = 0.0
        try {
            recorder.startRecording()
            while (state == Pause.State.WAITING || state == Pause.State.TALKING) {
                val slice = ShortArray(SLICE)
                if (recorder.read(slice, 0, SLICE) < SLICE || !linked()) return@withContext null
                heard += slice
                val level = sqrt(slice.sumOf { it.toDouble() * it } / SLICE)
                loudest = maxOf(loudest, level)
                state = pause.hear(level)
            }
        } finally {
            recorder.release()
        }
        Log.w("Assistant", "Turn: $state after ${heard.size / 10.0} s, loudest=${loudest.toInt()}")
        getSharedPreferences("assistant", Context.MODE_PRIVATE).edit()
            .putString("turn", "$state slices=${heard.size} loudest=${loudest.toInt()}").apply()
        if (state != Pause.State.DONE) return@withContext null
        ShortArray(heard.size * SLICE).also { all -> heard.forEachIndexed { i, s -> s.copyInto(all, i * SLICE) } }
    }

    companion object {
        fun intent(context: Context, question: String): Intent =
            Intent(context, TalkService::class.java).putExtra(QUESTION, question)
    }
}

/** Words in a recording, or null. */
internal suspend fun transcribe(context: Context, sound: ShortArray, rate: Int): String? {
    if (Build.VERSION.SDK_INT < 33) return null
    val (from, to) = ParcelFileDescriptor.createPipe()
    val bytes = ByteBuffer.allocate(sound.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    bytes.asShortBuffer().put(sound)
    val feeding = after.launch(Dispatchers.IO) {
        runCatching { ParcelFileDescriptor.AutoCloseOutputStream(to).use { it.write(bytes.array()) } }
    }
    val recognizer = if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    } else SpeechRecognizer.createSpeechRecognizer(context)
    return try {
        val (heard, error) = recognise(context, recognizer) {
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, from)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, rate)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        }
        if (heard == null) Log.w("Assistant", "No words, error $error")
        heard
    } finally {
        from.close()
        feeding.cancel()
    }
}
