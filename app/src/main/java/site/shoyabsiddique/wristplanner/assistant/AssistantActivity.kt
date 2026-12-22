package site.shoyabsiddique.wristplanner.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.WindowManager.LayoutParams
import android.widget.Toast
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.watch.Watch
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.sin

private const val TRY = "try"
private const val SAY = "text"

/** Finishes an answer after this window has closed. */
internal val after = MainScope()

/** The answer being worked out. */
private var answering: Job? = null

/**
 * Opened by the watch's assistant button: listens through the watch, answers aloud on it and
 * closes. A press from any other headset is passed on to the phone's usual assistant.
 */
class AssistantActivity : ComponentActivity() {
    private var running: Job? = null

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start(intent) else close("Allow the microphone to use the assistant.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Nothing is shown: a one pixel window that takes no touches. Android only lets an app
        // with a window on top use the microphone.
        window.setLayout(1, 1)
        window.setGravity(Gravity.TOP or Gravity.START)
        window.addFlags(
            LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_NOT_FOCUSABLE,
        )
        window.clearFlags(LayoutParams.FLAG_DIM_BEHIND)
        if (savedInstanceState != null) return finish()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askMic.launch(Manifest.permission.RECORD_AUDIO)
        } else start(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (running?.isActive != true) start(intent)
    }

    /** For what cannot be said on the watch. */
    private fun close(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun start(intent: Intent) {
        running = lifecycleScope.launch {
            try {
                converse(intent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                close("The assistant failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /** Hands the press to the phone's own assistant. False when there is none. */
    private fun forward(): Boolean {
        val command = Intent(Intent.ACTION_VOICE_COMMAND)
        val other = packageManager.queryIntentActivities(command, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo }.firstOrNull { it.packageName != packageName } ?: return false
        startActivity(command.setClassName(other.packageName, other.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
        return true
    }

    @SuppressLint("MissingPermission")
    private suspend fun converse(intent: Intent) {
        val tried = intent.getBooleanExtra(TRY, false)
        // Debug builds can be asked in writing over adb, to check answers without speaking.
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val written = intent.getStringExtra(SAY)?.takeIf { debuggable }
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            return close("Allow Nearby devices access in the app first.")
        }
        // A new press replaces an answer still on its way.
        answering?.cancelAndJoin()
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        val profile = headset(this) ?: return close("Headset audio is not available.")
        var opened: BluetoothDevice? = null
        var handedOver = false
        var quiet: AudioTrack? = null
        var voice: Voice? = null
        try {
            val watch = profile.connectedDevices.firstOrNull { it.address == Store.address }
            if (watch == null || !profile.startVoiceRecognition(watch)) {
                if (!tried && Assistant.forwards(this) && forward()) return
                return close("The watch is not connected for calls. Turn on call audio for it in Bluetooth settings.")
            }
            opened = watch
            // Android gives the audio to whichever headset pressed, even when another one was asked for.
            var holder: BluetoothDevice? = null
            var waited = 0
            while (holder == null && waited < 5_000) {
                delay(100)
                waited += 100
                holder = profile.connectedDevices.firstOrNull { profile.isAudioConnected(it) }
            }
            if (holder == null) return close("The watch audio did not open.")
            if (holder != watch) {
                opened = null
                profile.stopVoiceRecognition(holder)
                if (Assistant.forwards(this) && forward()) return
                return close("That button was not the watch's.")
            }
            // The watch hangs up on a quiet call, and stays silent on one opened again from the
            // phone, so something plays from the first moment to the last.
            quiet = silence()
            // Made ready while the question is being asked, as the watch allows little time.
            voice = Voice(applicationContext)
            delay(600)
            Ai.warm(this)
            val said = written ?: run {
                beep()
                listen()
            }
            // A question for the model becomes a call. The watch ends this assistant session
            // after about 17 seconds, too soon for a model, so hang up and let the service ring.
            if (said != null && Ai.isOn(this) && !Assistant.understands(said)) {
                Assistant.unsaid = null
                beep()
                quiet.release()
                opened = null
                profile.stopVoiceRecognition(watch)
                startForegroundService(TalkService.intent(this, said))
                return finish()
            }
            // Android may throw the hidden window away during a long answer, so the rest
            // does not depend on it. It takes over the watch link and closes it.
            val app = applicationContext
            opened = null
            handedOver = true
            val hold = quiet
            val speaker = voice
            answering = after.launch { reply(app, adapter, profile, watch, said, hold, speaker!!) }
        } finally {
            opened?.let { profile.stopVoiceRecognition(it) }
            if (!handedOver) quiet?.release()
            if (!handedOver) voice?.shutdown()
            if (!handedOver) adapter.closeProfileProxy(BluetoothProfile.HEADSET, profile)
        }
        finish()
    }

    /** What was said, or null. Recognition stays on the phone when the phone can do that. */
    private suspend fun listen(): String? {
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            val (heard, error) = recognise(this, SpeechRecognizer.createOnDeviceSpeechRecognizer(this))
            // Silence is an answer too; anything else means the on-device recogniser cannot be used.
            if (heard != null || error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) return heard
            Log.i("Assistant", "On-device recognition failed with $error")
            beep()
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return null
        return recognise(this, SpeechRecognizer.createSpeechRecognizer(this)).first
    }

    companion object {
        /** For the Try it button. */
        fun tryIntent(context: Context): Intent = Intent(context, AssistantActivity::class.java).putExtra(TRY, true)
    }
}

internal fun speech() = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
    .build()

/** Speaks on the watch only: it stops the moment the watch hangs up, so the phone stays silent. */
internal class Voice(context: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private val engine = TextToSpeech(context) { ready.complete(it == TextToSpeech.SUCCESS) }

    @Volatile
    private var done = CompletableDeferred<Unit>()

    /** Where in the text the voice has got to. */
    @Volatile
    private var reached = 0

    /** Says [text] while [linked]. Returns how much of it was said. */
    suspend fun say(text: String, linked: () -> Boolean): Int {
        if (withTimeoutOrNull(8_000) { ready.await() } != true || !linked()) return 0
        done = CompletableDeferred()
        reached = 0
        engine.setAudioAttributes(speech())
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                reached = start
            }

            override fun onDone(id: String?) {
                done.complete(Unit)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                done.complete(Unit)
            }
        })
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "answer")
        var waited = 0
        while (!done.isCompleted && waited < 30_000) {
            if (!linked()) {
                engine.stop()
                return reached
            }
            delay(100)
            waited += 100
        }
        return if (linked()) text.length else reached
    }

    fun shutdown() {
        engine.stop()
        engine.shutdown()
    }
}

internal suspend fun headset(context: Context): BluetoothHeadset? = withTimeoutOrNull(3_000) {
    suspendCancellableCoroutine { waiting ->
        context.getSystemService(BluetoothManager::class.java).adapter.getProfileProxy(
            context.applicationContext,
            object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (waiting.isActive) waiting.resume(proxy as BluetoothHeadset)
                }

                override fun onServiceDisconnected(profile: Int) {}
            },
            BluetoothProfile.HEADSET,
        )
    }
}

internal suspend fun recognise(
    context: Context,
    recognizer: SpeechRecognizer,
    extras: Intent.() -> Unit = {},
): Pair<String?, Int> {
    val result = CompletableDeferred<Pair<String?, Int>>()
    // Given a recording rather than the microphone, the phone's recogniser hands the words over in
    // segments or running guesses and leaves the final result empty.
    val segments = mutableListOf<String>()
    var guess = ""
    fun words(results: Bundle?) =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
    fun gathered(last: String = "") =
        segments.joinToString(" ").ifBlank { last.ifBlank { guess } }.ifBlank { null }
    recognizer.setRecognitionListener(object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            result.complete(gathered(words(results)) to 0)
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            words(segmentResults).takeIf { it.isNotEmpty() }?.let { segments += it }
            guess = ""
        }

        override fun onEndOfSegmentedSession() {
            result.complete(gathered() to 0)
        }

        override fun onError(error: Int) {
            result.complete(null to error)
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {
            words(partialResults).takeIf { it.isNotEmpty() }?.let { guess = it }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    })
    val language = Locale.getDefault().takeIf { it.language == "en" }?.toLanguageTag() ?: "en-US"
    try {
        recognizer.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                .apply(extras),
        )
        return withTimeoutOrNull(12_000) { result.await() } ?: (null to SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
    } finally {
        recognizer.destroy()
    }
}

/** Plays nothing, over and over, until released. */
private fun silence(): AudioTrack {
    val samples = ShortArray(16_000)
    val player = AudioTrack.Builder()
        .setAudioAttributes(speech())
        .setAudioFormat(
            AudioFormat.Builder().setSampleRate(16_000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
        )
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(samples.size * 2)
        .build()
    player.write(samples, 0, samples.size)
    player.setLoopPoints(0, samples.size, -1)
    player.play()
    return player
}

/** Works out the answer and says it on the watch, whose audio is open when this starts. */
@SuppressLint("MissingPermission")
private suspend fun reply(
    context: Context,
    adapter: BluetoothAdapter,
    profile: BluetoothHeadset,
    watch: BluetoothDevice,
    said: String?,
    quiet: AudioTrack?,
    voice: Voice,
) {
    fun linked() = profile.isAudioConnected(watch)

    // What the watch did not get to hear, kept for when it is asked to continue.
    val missed = StringBuilder()
    suspend fun say(text: String) {
        val from = if (missed.isEmpty()) voice.say(text, ::linked) else 0
        if (from >= text.length) return
        if (missed.isNotEmpty()) missed.append(' ')
        missed.append(text.substring(from).trim())
        if (said != null) Assistant.unsaid = missed.toString()
    }

    try {
        val answer = if (said == null) "I didn't catch that." else Assistant.answer(context, said)
        if (said != null) Assistant.unsaid = null
        say(answer)
        if (said != null) Assistant.remember(context, Exchange(said, answer))
        if (linked()) delay(300)
        if (Assistant.showsOnWatch(context)) after.launch { Watch.deliver(answer.take(100), urgent = false) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Assistant", "No answer", e)
    } finally {
        voice.shutdown()
        quiet?.release()
        profile.stopVoiceRecognition(watch)
        adapter.closeProfileProxy(BluetoothProfile.HEADSET, profile)
    }
}

internal suspend fun beep() {
    val rate = 16_000
    val samples = ShortArray(rate / 4) { i -> (sin(2 * PI * 880 * i / rate) * 16_000).toInt().toShort() }
    val player = AudioTrack.Builder()
        .setAudioAttributes(speech())
        .setAudioFormat(
            AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
        )
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(samples.size * 2)
        .build()
    try {
        player.write(samples, 0, samples.size)
        player.play()
        delay(350)
    } finally {
        player.release()
    }
}
