package site.shoyabsiddique.wristplanner

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import site.shoyabsiddique.wristplanner.data.Sample
import site.shoyabsiddique.wristplanner.health.Zone
import site.shoyabsiddique.wristplanner.reminders.Entry
import site.shoyabsiddique.wristplanner.reminders.Reminder
import site.shoyabsiddique.wristplanner.watch.FaceUpload
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.widget.Task
import site.shoyabsiddique.wristplanner.workout.Workout
import java.time.LocalDate
import java.time.ZoneId
import site.shoyabsiddique.wristplanner.widget.Kind
import site.shoyabsiddique.wristplanner.widget.Painter
import site.shoyabsiddique.wristplanner.widget.Snapshot
import java.io.File

/**
 * Debug builds only, driven from a computer:
 *   --es hex feea100561      sends a raw packet to the watch
 *   --es face sunset.bin     sends that file, from the app's files folder, as the face background
 *   --es dump all            draws every widget to files/widget_<Kind>.png
 *   --es dump sample         the same from made-up data, for the README, to files/sample_<Kind>.png
 *   --es pin Rings           asks the launcher to pin that widget
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("dump")?.let { dump(context, it == "sample"); return }
        intent.getStringExtra("pin")?.let { pin(context, it); return }
        intent.getStringExtra("face")?.let { face(context, it); return }
        val hex = intent.getStringExtra("hex") ?: return
        val packet = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        CoroutineScope(Dispatchers.Default).launch { Watch.client.send(packet) }
    }

    private fun face(context: Context, name: String) {
        val data = File(context.filesDir, name).readBytes()
        require(data.size == FaceUpload.SIZE) { "expected ${FaceUpload.SIZE} bytes, got ${data.size}" }
        CoroutineScope(Dispatchers.Default).launch {
            var shown = -10
            val problem = Watch.client.sendBackground(data) { percent ->
                if (percent >= shown + 10) {
                    shown = percent
                    Log.i("WristFace", "$percent%")
                }
            }
            Log.i("WristFace", problem ?: "done")
        }
    }

    private fun dump(context: Context, sample: Boolean) {
        val pending = goAsync()
        Thread {
            try {
                val data = if (sample) sampleSnapshot() else Snapshot.load()
                val density = context.resources.displayMetrics.density
                Kind.entries.forEach { kind ->
                    File(context.filesDir, "${if (sample) "sample" else "widget"}_${kind.name}.png").outputStream().use {
                        Painter(density).draw(kind, data, kind.w, kind.h).compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun pin(context: Context, name: String) {
        val cls = Class.forName("site.shoyabsiddique.wristplanner.widget.${name}Widget")
        AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, cls), null, null)
    }

    /** Made-up data, so pictures of the widgets can be published without anyone's health records. */
    private fun sampleSnapshot(): Snapshot {
        val day = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val hour = 3_600_000L
        val now = day + 14 * hour + 30 * 60_000L
        val beats = listOf(58, 56, 55, 57, 60, 64, 82, 96, 74, 88, 92, 78, 84, 118, 131)
        val heart = beats.mapIndexed { i, v -> Sample(day + i * hour + 12 * 60_000L, v) }
        val remind = Reminder(id = 1, title = "Stretch break", start = 15 * 60)
        val tasks = listOf(
            Task("Drink water", "09:00", true, 2, day + 9 * hour),
            Task("Take vitamins", "12:00", true, 3, day + 12 * hour),
            Task("Stretch break", "15:00", false, 1, day + 15 * hour),
            Task("Evening walk", "18:30", false, 4, day + 18 * hour + 30 * 60_000L),
            Task("Plan tomorrow", "21:00", false, 5, day + 21 * hour),
        )
        val bars = FloatArray(24).also { b ->
            listOf(7 to 420f, 8 to 1250f, 9 to 380f, 10 to 220f, 11 to 310f, 12 to 960f, 13 to 540f, 14 to 410f).forEach { (h, v) -> b[h] = v }
        }
        return Snapshot(
            now = now, steps = 4520, stepGoal = 8000, stepBars = bars.toList(),
            heart = heart.last(), heartToday = heart, resting = 58,
            shares = listOf(0.62f, 0.24f, 0.10f, 0.03f, 0.01f), zone = Zone.Cardio,
            done = 2, planned = 5, readingHours = 11, readingGoal = 12,
            next = Entry(remind, day + 15 * hour, day + 15 * hour),
            workout = Workout(day - 6 * hour, day - 5 * hour, 0, 2710, 3380, 2640, 168, 112, List(30) { 95 + (it * 7) % 30 }),
            week = listOf(6120, 8420, 9810, 5230, 11040, 7390, 4520), streak = 3,
            streakDots = listOf(false, true, true, false, true, false, false),
            oxygen = Sample(now - 2 * hour, 98), hrv = Sample(now - 5 * hour, 54), tasks = tasks,
        )
    }
}
