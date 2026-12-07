package site.shoyabsiddique.wristplanner.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.hrv.Frame
import site.shoyabsiddique.wristplanner.hrv.Hrv
import site.shoyabsiddique.wristplanner.hrv.HrvResult
import site.shoyabsiddique.wristplanner.hrv.PulseCamera

/** The camera needs a few seconds to settle its exposure; those are thrown away. */
private const val SETTLE = 5.0
private const val RECORD = 60.0

/** A measurement in progress: frames since the finger was last placed. */
private class Recording {
    private val frames = mutableListOf<Frame>()
    private var lifted = 0.0

    fun add(frame: Frame) {
        if (frame.finger) {
            lifted = 0.0
            frames += frame
        } else {
            if (lifted == 0.0) lifted = frame.seconds
            // A flicker is tolerated; half a second off the lens starts again.
            if (frame.seconds - lifted > 0.5) frames.clear()
        }
    }

    val seconds get() = if (frames.size < 2) 0.0 else frames.last().seconds - frames.first().seconds

    private fun settled() = frames.filter { it.seconds - frames.first().seconds >= SETTLE }

    /** Red carries the pulse through a finger; green takes over only if red is washed out. */
    private fun series(part: List<Frame>): Pair<DoubleArray, DoubleArray> {
        val washedOut = part.sumOf { it.red } > 245.0 * part.size
        return part.map { it.seconds - part.first().seconds }.toDoubleArray() to
            part.map { if (washedOut) it.green else it.red }.toDoubleArray()
    }

    /** The last five seconds of the pulse wave, for drawing. */
    fun wave(): List<Float> {
        val recent = settled().takeLast(150)
        if (recent.size < 30) return emptyList()
        val (times, values) = series(recent)
        return Hrv.clean(times, values).map { it.toFloat() }
    }

    fun result(): HrvResult? {
        val (times, values) = series(settled())
        return Hrv.analyse(times, values)
    }
}

private sealed interface State {
    data object NeedsPermission : State
    data class Running(val seconds: Double = 0.0, val wave: List<Float> = emptyList()) : State
    data class Done(val result: HrvResult, val comparison: String) : State
    data class Failed(val reason: String) : State
}

@Composable
fun HrvScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    var allowed by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<State>(if (allowed) State.Running() else State.NeedsPermission) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        state = if (granted) State.Running() else State.Failed("Camera access is needed to see your pulse.")
    }

    DisposableEffect(allowed, attempt) {
        if (!allowed) {
            ask.launch(Manifest.permission.CAMERA)
            return@DisposableEffect onDispose {}
        }
        view.keepScreenOn = true
        val recording = Recording()
        val main = view.handler ?: android.os.Handler(context.mainLooper)
        var finished = false
        var count = 0
        lateinit var camera: PulseCamera
        // The last attempt's colour averages, kept to diagnose readings that fail.
        val trace = StringBuilder()
        fun saveTrace() = synchronized(trace) {
            if (trace.isNotEmpty()) context.filesDir.resolve("hrv.log").writeText(trace.toString())
        }
        fun finish(next: () -> State) {
            finished = true
            camera.close()
            saveTrace()
            main.post { state = next() }
        }
        camera = PulseCamera(
            context.applicationContext,
            onFrame = { frame ->
                if (!finished) {
                    synchronized(trace) {
                        trace.append("${frame.seconds} ${frame.red} ${frame.green} ${frame.blue.toInt()}\n")
                    }
                    recording.add(frame)
                    val seconds = recording.seconds
                    if (seconds >= SETTLE + RECORD) {
                        val result = recording.result()
                        finish {
                            if (result == null) {
                                State.Failed("The signal was too uneven to trust. Rest your hand on something and keep still.")
                            } else {
                                val month = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
                                val earlier = Store.samples(Metric.Hrv, month).map { it.value }
                                Store.record(Metric.Hrv, result.rmssd)
                                State.Done(result, Hrv.compare(result.rmssd, earlier))
                            }
                        }
                    } else if (count++ % 5 == 0) {
                        val wave = recording.wave()
                        main.post { if (!finished) state = State.Running(seconds, wave) }
                    }
                }
            },
            onFailure = { reason -> if (!finished) finish { State.Failed(reason) } },
        )
        camera.open()

        // Leaving the app must switch the flash off.
        val lifecycle = (context as ComponentActivity).lifecycle
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) onBack() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            finished = true
            camera.close()
            saveTrace()
            view.keepScreenOn = false
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Heart rate variability", style = MaterialTheme.typography.headlineMedium)
            when (val now = state) {
                State.NeedsPermission -> Note("Waiting for camera access.")
                is State.Running -> {
                    Note("Sit still. Cover the back camera and the flash with one fingertip, pressing lightly.")
                    Text(
                        when {
                            now.seconds == 0.0 -> "Waiting for your finger…"
                            now.seconds < SETTLE -> "Settling…"
                            else -> "${(SETTLE + RECORD - now.seconds).toInt() + 1} s left"
                        },
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    LinearProgressIndicator(
                        progress = { (now.seconds / (SETTLE + RECORD)).toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Wave(now.wave)
                }
                is State.Done -> {
                    Text("${now.result.rmssd} ms", style = MaterialTheme.typography.displayLarge)
                    Note("Pulse ${now.result.pulse} bpm, from ${now.result.beats} beats")
                    Note(now.comparison)
                    Note("Saved. This is a phone camera estimate, not a medical measurement.")
                    Button(onClick = onBack) { Text("Done") }
                }
                is State.Failed -> {
                    Note(now.reason)
                    Button(onClick = {
                        if (allowed) {
                            state = State.Running()
                            attempt++
                        } else {
                            ask.launch(Manifest.permission.CAMERA)
                        }
                    }) { Text("Try again") }
                }
            }
            if (state !is State.Done) TextButton(onClick = onBack) { Text("Cancel") }
        }
    }
}

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)

@Composable
private fun Wave(values: List<Float>) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        if (values.size < 2) return@Canvas
        val min = values.min()
        val span = (values.max() - min).coerceAtLeast(0.01f)
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, value ->
            val point = Offset(i * step, size.height - (value - min) / span * size.height)
            if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        drawPath(path, color, style = Stroke(width = 3.dp.toPx()))
    }
}
