package site.shoyabsiddique.wristplanner.assistant

import android.content.Context
import android.os.Build
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import site.shoyabsiddique.wristplanner.rules.Http
import site.shoyabsiddique.wristplanner.rules.Vault
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

const val KEEP_NEVER = 0
const val KEEP_A_WHILE = 1
const val KEEP_ALWAYS = 2

private const val WHILE_MILLIS = 10 * 60_000L
private const val MOST_SPOKEN = 400
private const val KEY = "gemini_key"
private const val GEMINI = "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent"

/** Makes a model's reply fit to be spoken: no working out, no formatting, not too long. */
fun spoken(reply: String): String {
    val text = reply
        .replace(Regex("(?s)<think>.*?(</think>|$)"), " ")
        .replace(Regex("[*#_`>|]+"), " ")
        // Small models slip in Chinese or Japanese, which the voice cannot read with the rest.
        .replace(Regex("[\\u3040-\\u30ff\\u4e00-\\u9fff]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (text.length <= MOST_SPOKEN) return text
    val cut = text.take(MOST_SPOKEN)
    val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
    return if (end > 40) cut.take(end + 1) else cut.substringBeforeLast(' ') + "…"
}

/** The whole sentences in [text]. Until it is [finished] the last one may still be growing. */
fun sentences(text: String, finished: Boolean): List<String> {
    val parts = text.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
    return if (finished) parts else parts.dropLast(1)
}

/** Answers questions the assistant has no answer of its own to. */
object Ai {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var engine: Engine? = null
    private var loaded: String? = null
    private var release: Job? = null

    @Volatile
    private var talking: Conversation? = null

    private fun prefs(context: Context) = context.getSharedPreferences("ai", Context.MODE_PRIVATE)

    fun isOn(context: Context) = prefs(context).getBoolean("on", false)

    fun model(context: Context): Model = prefs(context).getString("model", null)
        .let { id -> MODELS.find { it.id == id } ?: MODELS.first() }

    fun keep(context: Context) = prefs(context).getInt("keep", KEEP_A_WHILE)

    fun setOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("on", on).apply()
        settle(context)
    }

    fun setModel(context: Context, model: Model) {
        prefs(context).edit().putString("model", model.id).apply()
        settle(context)
    }

    fun setKeep(context: Context, keep: Int) {
        prefs(context).edit().putInt("keep", keep).apply()
        settle(context)
    }

    fun hasKey(context: Context) = Vault(context).read(KEY) != null

    fun setKey(context: Context, key: String?) {
        if (key.isNullOrBlank()) Vault(context).prefs.edit().remove(KEY).apply() else Vault(context).write(KEY, key.trim())
    }

    /** Whether the chosen model has what it needs to answer. */
    fun ready(context: Context): Boolean {
        val model = model(context)
        return if (model.file == null) hasKey(context) else Models.state(context, model) == ModelState.Ready
    }

    /** Frees a model that is no longer wanted, and loads one that is to be kept. */
    private fun settle(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val wanted = isOn(app) && model(app).id == loaded && keep(app) != KEEP_NEVER
            if (!wanted) lock.withLock { unload() }
            start(app)
        }
    }

    /** Called when the app starts. */
    fun start(context: Context) {
        val app = context.applicationContext
        // A load that never finished took the app down with it; do not do that again on every start.
        if (isOn(app) && keep(app) == KEEP_ALWAYS && !prefs(app).getBoolean("loading", false)) warm(app)
    }

    /** Loads the model ahead of a question, so the answer is not kept waiting as long. */
    fun warm(context: Context) {
        val app = context.applicationContext
        if (!isOn(app) || keep(app) == KEEP_NEVER) return
        val model = model(app)
        if (model.file == null || !ready(app)) return
        scope.launch {
            lock.withLock {
                runCatching { load(app, model) }.onFailure { Log.w("Ai", "The model did not load", it) }
                rest(app)
            }
        }
    }

    /**
     * The answer, or a sentence saying why there is none. A model on the phone also hands each
     * sentence to [onSentence] as soon as it has written it.
     */
    suspend fun ask(
        context: Context,
        question: String,
        before: List<Exchange> = emptyList(),
        onSentence: (String) -> Unit = {},
    ): String {
        val app = context.applicationContext
        val model = model(app)
        if (!ready(app)) {
            return if (model.file == null) "Add your Gemini key in the app first." else "Download the model in the app first."
        }
        val from = System.currentTimeMillis()
        val answering = scope.async {
            try {
                if (model.file == null) online(app, question, before) else local(app, model, question, before, onSentence)
            } catch (e: Throwable) {
                Log.w("Ai", "No answer", e)
                if (model.file == null) "I could not reach Gemini." else "The model on your phone failed to answer."
            }
        }
        return withTimeoutOrNull(90_000) { answering.await().also { Log.i("Ai", "Answered in ${System.currentTimeMillis() - from} ms") } } ?: run {
            talking?.cancelProcess()
            "That took too long."
        }
    }

    private fun instruction(before: List<Exchange>) =
        "You are a voice assistant on a wrist watch. Answer in one short spoken sentence, under 15 words. " +
            "Plain text only, with no lists or formatting. If you do not know, or it needs live information you " +
            "do not have, say so. Today is " +
            LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)) + "." +
            before.joinToString("") { " Earlier they asked \"${it.asked}\" and you answered \"${it.answered}\"." }

    private suspend fun local(
        context: Context,
        model: Model,
        question: String,
        before: List<Exchange>,
        onSentence: (String) -> Unit,
    ): String = lock.withLock {
        release?.cancel()
        try {
            load(context, model).createConversation(ConversationConfig(systemInstruction = Contents.of(instruction(before)))).use { talk ->
                talking = talk
                // Qwen works its answer out at length unless told not to.
                val asked = if (model.id == "qwen") "$question /no_think" else question
                val reply = StringBuilder()
                var handed = 0
                talk.sendMessageAsync(asked).collect { piece ->
                    piece.contents.contents.filterIsInstance<Content.Text>().forEach { reply.append(it.text) }
                    val whole = sentences(spoken(reply.toString()), finished = false)
                    while (handed < whole.size) onSentence(whole[handed++])
                }
                val answer = spoken(reply.toString()).ifBlank { "I have no answer for that." }
                sentences(answer, finished = true).drop(handed).forEach(onSentence)
                answer
            }
        } finally {
            talking = null
            rest(context)
        }
    }

    /** Keeps the model as long as the setting says. Only with [lock] held. */
    private fun rest(context: Context) {
        release?.cancel()
        when (keep(context)) {
            KEEP_NEVER -> unload()
            KEEP_A_WHILE -> release = scope.launch {
                delay(WHILE_MILLIS)
                lock.withLock { unload() }
            }
        }
    }

    private fun unload() {
        runCatching { engine?.close() }
        engine = null
        loaded = null
    }

    private fun load(context: Context, model: Model): Engine {
        engine?.takeIf { loaded == model.id }?.let { return it }
        unload()
        check(Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) { "Models need a 64-bit phone" }
        val prefs = prefs(context)
        val began = System.currentTimeMillis()
        // The graphics chip is faster, but on some phones it takes the app down. Remember if it did.
        if (prefs.getBoolean("gpuTrying", false)) prefs.edit().putBoolean("gpuBroken", true).putBoolean("gpuTrying", false).commit()
        prefs.edit().putBoolean("loading", true).commit()
        fun open(backend: Backend): Engine {
            val made = Engine(
                EngineConfig(
                    modelPath = Models.file(context, model).path,
                    backend = backend,
                    maxNumTokens = 1024,
                    cacheDir = context.cacheDir.path,
                ),
            )
            try {
                made.initialize()
            } catch (e: Throwable) {
                runCatching { made.close() }
                throw e
            }
            return made
        }
        try {
            var made: Engine? = null
            if (!prefs.getBoolean("gpuBroken", false)) {
                prefs.edit().putBoolean("gpuTrying", true).commit()
                made = runCatching { open(Backend.GPU()) }.onFailure { Log.i("Ai", "No GPU for this model", it) }.getOrNull()
                prefs.edit().putBoolean("gpuTrying", false).commit()
            }
            val ready = made ?: open(Backend.CPU())
            Log.i("Ai", "Loaded ${model.id} on the ${if (made != null) "GPU" else "CPU"} in ${System.currentTimeMillis() - began} ms")
            engine = ready
            loaded = model.id
            return ready
        } finally {
            prefs.edit().putBoolean("loading", false).commit()
        }
    }

    private fun online(context: Context, question: String, before: List<Exchange>): String {
        fun parts(text: String) = JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))
        val body = JSONObject()
            .put("system_instruction", parts(instruction(before)))
            .put("contents", JSONArray().put(parts(question).put("role", "user")))
        val reply = Http.send("POST", GEMINI, listOf("x-goog-api-key" to Vault(context).read(KEY)!!), body.toString())
        if (reply.code != 200) {
            Log.w("Ai", "Gemini replied ${reply.code}")
            return when (reply.code) {
                400, 401, 403 -> "Gemini did not accept your key."
                429 -> "You have reached Gemini's limit for now."
                else -> "Gemini could not answer just now."
            }
        }
        val answer = JSONObject(reply.body).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        return spoken((0 until answer.length()).joinToString("") { answer.getJSONObject(it).optString("text") })
    }
}
