package site.shoyabsiddique.wristplanner.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import site.shoyabsiddique.wristplanner.health.Zone
import site.shoyabsiddique.wristplanner.reminders.localTime
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min

private val CARD = Color.parseColor("#1C1C1E")
private val RAISED = Color.parseColor("#2C2C2E")
private val LABEL = Color.parseColor("#8E8E93")
private val STUB = Color.parseColor("#3A3A3C")
private val RED = Color.parseColor("#FA114F")
private val GREEN = Color.parseColor("#92E82A")
private val BLUE = Color.parseColor("#1EEAEF")
private val LIME = Color.parseColor("#B6F500")
private val LAVENDER = Color.parseColor("#8E8CFF")
private val AMBER = Color.parseColor("#FFB020")
private val RED_TRACK = Color.parseColor("#4A1224")
private val GREEN_TRACK = Color.parseColor("#2A3D10")
private val BLUE_TRACK = Color.parseColor("#0E3A3C")

fun zoneInk(zone: Zone): Int = when (zone) {
    Zone.Rest -> LABEL
    Zone.Light -> BLUE
    Zone.Cardio -> GREEN
    Zone.Hard -> AMBER
    Zone.Peak -> RED
}

/** Draws one widget into a bitmap. Everything is laid out in dp and scaled to the screen. */
class Painter(private val density: Float) {
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val medium = Typeface.create(Typeface.DEFAULT, 600, false)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private lateinit var c: Canvas
    private var w = 0f
    private var h = 0f

    fun draw(kind: Kind, data: Snapshot, widthDp: Float, heightDp: Float): Bitmap {
        w = widthDp
        h = heightDp
        val bitmap = Bitmap.createBitmap((w * density).toInt().coerceAtLeast(1), (h * density).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        c = Canvas(bitmap)
        c.scale(density, density)
        when (kind) {
            Kind.Rings -> rings(data)
            Kind.StepsHeart -> stepsHeart(data)
            Kind.RestingZones -> restingZones(data)
            Kind.LastWorkout -> lastWorkout(data)
            Kind.NextGoals -> nextGoals(data)
            Kind.StepGoal -> stepGoal(data)
            Kind.Streak -> streak(data)
            Kind.WeeklySteps -> weekly(data)
            Kind.HeartLine -> heartLine(data)
            Kind.Checklist -> checklist(data)
            Kind.Oxygen -> reading("Blood oxygen", data.oxygen?.value?.toString(), "%", BLUE)
            Kind.Variability -> reading("Variability", data.hrv?.value?.toString(), "ms", GREEN)
            Kind.Quick -> quick()
        }
        return bitmap
    }

    private fun card(color: Int = CARD) {
        paint.reset(); paint.isAntiAlias = true; paint.color = color
        c.drawRoundRect(0f, 0f, w, h, 22f, 22f, paint)
    }

    private fun text(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT, strike: Boolean = false) {
        paint.reset(); paint.isAntiAlias = true
        paint.typeface = if (bold) medium else regular
        paint.textSize = size; paint.color = color; paint.textAlign = align; paint.isStrikeThruText = strike
        c.drawText(s, x, y, paint)
    }

    private fun measure(s: String, size: Float, bold: Boolean): Float {
        paint.reset(); paint.typeface = if (bold) medium else regular; paint.textSize = size
        return paint.measureText(s)
    }

    /** A bold number followed by a small upper-case unit. Returns the right edge. */
    private fun number(value: String, unit: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT): Float {
        val gap = if (unit.isEmpty()) 0f else 3f
        val unitSize = size * 0.46f
        val vw = measure(value, size, true)
        val uw = if (unit.isEmpty()) 0f else measure(unit.uppercase(), unitSize, true)
        val total = vw + gap + uw
        val start = if (align == Paint.Align.RIGHT) x - total else x
        text(value, start, y, size, color, true)
        if (unit.isNotEmpty()) text(unit.uppercase(), start + vw + gap, y, unitSize, color, true)
        return start + total
    }

    private fun ring(cx: Float, cy: Float, r: Float, stroke: Float, progress: Float, track: Int, color: Int) {
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = stroke
        paint.color = track
        c.drawCircle(cx, cy, r, paint)
        if (progress <= 0f) return
        paint.color = color; paint.strokeCap = Paint.Cap.ROUND
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        if (progress >= 1f) c.drawCircle(cx, cy, r, paint) else c.drawArc(oval, -90f, 360f * progress, false, paint)
    }

    private fun bars(values: List<Float>, x: Float, y: Float, width: Float, height: Float, color: Int, highlightLast: Int = 0) {
        val top = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val slot = width / values.size
        val bar = slot * 0.46f
        paint.reset(); paint.isAntiAlias = true
        values.forEachIndexed { i, v ->
            val tall = if (v <= 0f) 3f else max(4f, v / top * height)
            paint.color = if (v <= 0f) STUB else if (i >= values.size - highlightLast) LIME else color
            val left = x + i * slot + (slot - bar) / 2
            c.drawRoundRect(left, y + height - tall, left + bar, y + height, bar / 2, bar / 2, paint)
        }
    }

    private fun small(text: String) = text.takeIf { it.isNotEmpty() }

    private fun rings(d: Snapshot) {
        card()
        val r = min(w, h) / 2 - 10
        val stroke = r * 0.27f
        val cx = w / 2; val cy = h / 2
        ring(cx, cy, r - stroke / 2, stroke, d.ringSteps, RED_TRACK, RED)
        ring(cx, cy, r - stroke * 1.5f - 1.5f, stroke, d.ringReminders, GREEN_TRACK, GREEN)
        ring(cx, cy, r - stroke * 2.5f - 3f, stroke, d.ringReadings, BLUE_TRACK, BLUE)
    }

    private fun stepsHeart(d: Snapshot) {
        card()
        text("Steps", 16f, 28f, 12f, LABEL)
        number("%,d".format(d.steps), "", 16f, 58f, 30f, LAVENDER)
        text("Heart rate", w - 16f, 28f, 12f, LABEL, align = Paint.Align.RIGHT)
        number(d.heart?.value?.toString() ?: "–", "bpm", w - 16f, 58f, 30f, RED, Paint.Align.RIGHT)
        val chartTop = 72f
        bars(d.stepBars, 12f, chartTop, w - 24f, h - chartTop - 26f, LAVENDER)
        val labels = listOf("12A", "6A", "12P", "6P")
        labels.forEachIndexed { i, s ->
            val x = 12f + (w - 24f) * i / 3f
            text(s, x, h - 10f, 11f, LABEL, align = when (i) { 0 -> Paint.Align.LEFT; 3 -> Paint.Align.RIGHT; else -> Paint.Align.CENTER })
        }
    }

    private fun restingZones(d: Snapshot) {
        card()
        text("Resting heart rate", 16f, 26f, 12f, LABEL)
        number(d.resting?.toString() ?: "–", "bpm", 16f, 60f, 32f, RED)
        text("Last 7 days", 16f, 76f, 11f, LABEL)
        text("Now", w - 16f, 26f, 12f, LABEL, align = Paint.Align.RIGHT)
        text(d.zone?.label ?: "No reading", w - 16f, 56f, 20f, d.zone?.let(::zoneInk) ?: LABEL, true, Paint.Align.RIGHT)
        zoneStrip(d, 16f, h - 30f, w - 32f)
    }

    private fun zoneStrip(d: Snapshot, x: Float, y: Float, width: Float) {
        val clip = Path().apply { addRoundRect(RectF(x, y, x + width, y + 10f), 5f, 5f, Path.Direction.CW) }
        c.save(); c.clipPath(clip)
        paint.reset(); paint.color = RAISED; c.drawRect(x, y, x + width, y + 10f, paint)
        var at = x
        val total = d.shares.sum().coerceAtLeast(0.0001f)
        d.shares.forEachIndexed { i, s ->
            if (s <= 0f) return@forEachIndexed
            val part = width * s / total
            paint.color = zoneInk(Zone.entries[i])
            c.drawRect(at, y, at + part - 2f, y + 10f, paint)
            at += part
        }
        c.restore()
        var lx = x
        Zone.entries.forEachIndexed { i, z ->
            val pct = Math.round(d.shares[i] * 100)
            if (pct == 0) return@forEachIndexed
            val label = "${z.label} $pct%"
            if (lx + 10f + measure(label, 11f, false) > x + width) return@forEachIndexed
            paint.reset(); paint.isAntiAlias = true; paint.color = zoneInk(z)
            c.drawCircle(lx + 3.5f, y + 20f, 3.5f, paint)
            text(label, lx + 10f, y + 24f, 11f, LABEL)
            lx += 10f + measure(label, 11f, false) + 10f
        }
    }

    private fun lastWorkout(d: Snapshot) {
        card(Color.parseColor("#1A2608"))
        val wk = d.workout
        if (wk == null) {
            text("Last workout", 16f, 30f, 12f, LIME)
            text("No workouts yet", 16f, 62f, 20f, Color.WHITE, true)
            text("Record one on the watch, then sync.", 16f, 84f, 12f, LABEL)
            return
        }
        paint.reset(); paint.isAntiAlias = true; paint.color = LIME
        c.drawCircle(36f, 34f, 19f, paint)
        paint.color = Color.BLACK
        val tri = Path().apply { moveTo(31f, 25f); lineTo(31f, 43f); lineTo(45f, 34f); close() }
        c.drawPath(tri, paint)
        text(wk.name, 64f, 32f, 20f, Color.WHITE, true)
        text(localTime(wk.startedAt).format(DateTimeFormatter.ofPattern("EEE, MMM d · HH:mm")), 64f, 50f, 11f, LABEL)
        text("Last workout", w - 16f, 28f, 11f, LIME, align = Paint.Align.RIGHT)
        val stats = buildList {
            add(Triple("Time", clock(wk.seconds), ""))
            if (wk.distance > 0) add(Triple("Distance", if (wk.distance < 1000) wk.distance.toString() else "%.2f".format(wk.distance / 1000.0), if (wk.distance < 1000) "m" else "km"))
            add(Triple("Energy", wk.calories.toString(), "kcal"))
            if (wk.averageHeart > 0) add(Triple("Avg HR", wk.averageHeart.toString(), ""))
        }
        val labelSize = 11f
        fun widthsAt(size: Float) = stats.map { (label, value, unit) ->
            max(measure(label, labelSize, false), measure(value, size, true) + if (unit.isEmpty()) 0f else 3f + measure(unit.uppercase(), size * 0.46f, true))
        }
        var numSize = 22f
        while (numSize > 14f && widthsAt(numSize).sum() + 6f * (stats.size - 1) > w - 32f) numSize -= 1f
        val widths = widthsAt(numSize)
        val gap = ((w - 32f - widths.sum()) / (stats.size - 1).coerceAtLeast(1)).coerceAtLeast(6f)
        var x = 16f
        stats.forEachIndexed { i, (label, value, unit) ->
            text(label, x, h - 38f, labelSize, LABEL)
            number(value, unit, x, h - 14f, numSize, LIME)
            x += widths[i] + gap
        }
    }

    private fun clock(seconds: Int): String =
        if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)

    private fun nextGoals(d: Snapshot) {
        card()
        val next = d.next
        text(if (next == null) "NEXT UP" else "NEXT UP · " + localTime(next.shownAt).let { "%02d:%02d".format(it.hour, it.minute) }, 16f, h / 2 - 8f, 11f, LIME)
        val bx = w - 126f
        var title = next?.reminder?.title ?: "Nothing planned"
        var size = 20f
        while (size > 14f && measure(title, size, true) > bx - 28f) size -= 1f
        while (title.length > 3 && measure(title, size, true) > bx - 28f) title = title.dropLast(2).trimEnd() + "…"
        text(title, 16f, h / 2 + 18f, size, Color.WHITE, true)
        miniBar("Steps", d.ringSteps, "${Math.round(d.ringSteps.coerceAtMost(9.99f) * 100)}%", RED, RED_TRACK, bx, h / 2 - 20f)
        miniBar("Reminders", d.ringReminders, "${d.done}/${d.planned}", GREEN, GREEN_TRACK, bx, h / 2 + 8f)
    }

    private fun miniBar(label: String, p: Float, value: String, color: Int, track: Int, x: Float, y: Float) {
        val width = 110f
        text(label, x, y, 11f, LABEL)
        text(value, x + width, y, 11f, color, true, Paint.Align.RIGHT)
        paint.reset(); paint.isAntiAlias = true; paint.color = track
        c.drawRoundRect(x, y + 5f, x + width, y + 11f, 3f, 3f, paint)
        if (p > 0f) { paint.color = color; c.drawRoundRect(x, y + 5f, x + width * p.coerceAtMost(1f), y + 11f, 3f, 3f, paint) }
    }

    private fun stepGoal(d: Snapshot) {
        card()
        val r = min(w, h) / 2 - 12
        val stroke = r * 0.2f
        ring(w / 2, h / 2, r - stroke / 2, stroke, d.ringSteps, RED_TRACK, RED)
        text("%,d".format(d.steps), w / 2, h / 2 + 4f, 22f, Color.WHITE, true, Paint.Align.CENTER)
        text("of %,d".format(d.stepGoal), w / 2, h / 2 + 22f, 11f, LABEL, align = Paint.Align.CENTER)
    }

    private fun streak(d: Snapshot) {
        card()
        val cx = 34f
        val flame = Path().apply {
            moveTo(cx, 18f)
            cubicTo(cx + 4f, 28f, cx + 14f, 30f, cx + 12f, 44f)
            cubicTo(cx + 11f, 54f, cx - 11f, 54f, cx - 12f, 44f)
            cubicTo(cx - 12f, 38f, cx - 7f, 35f, cx - 6f, 29f)
            cubicTo(cx - 2f, 32f, cx - 1f, 34f, cx, 34f)
            cubicTo(cx + 1f, 28f, cx - 3f, 24f, cx, 18f)
            close()
        }
        paint.reset(); paint.isAntiAlias = true; paint.color = if (d.streak > 0) AMBER else STUB
        c.drawPath(flame, paint)
        number(d.streak.toString(), "", 62f, 50f, 38f, Color.WHITE)
        text("Day streak", 16f, h - 38f, 13f, Color.WHITE)
        val gap = (w - 32f - 9f) / 6f
        d.streakDots.forEachIndexed { i, on ->
            paint.reset(); paint.isAntiAlias = true; paint.color = if (on) GREEN else STUB
            c.drawCircle(20.5f + i * gap, h - 22f, 4.5f, paint)
        }
        text("Step goal, 7 days", 16f, h - 6f, 11f, LABEL)
    }

    private fun weekly(d: Snapshot) {
        card()
        text("This week", 16f, 28f, 13f, Color.WHITE)
        val avg = d.week.filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()?.toInt() ?: 0
        text("Avg %,d steps".format(avg), w - 16f, 28f, 12f, LABEL, align = Paint.Align.RIGHT)
        bars(d.week.map { it.toFloat() }, 12f, 42f, w - 24f, h - 42f - 28f, LAVENDER, highlightLast = 1)
        val today = java.time.LocalDate.now()
        d.week.indices.forEach { i ->
            val day = today.minusDays((6 - i).toLong()).dayOfWeek.name.take(1)
            text(day, 12f + (w - 24f) * (i + 0.5f) / 7f, h - 10f, 11f, if (i == 6) LIME else LABEL, align = Paint.Align.CENTER)
        }
    }

    private fun heartLine(d: Snapshot) {
        card()
        text("Heart rate · live", 16f, 28f, 12f, LABEL)
        number(d.heart?.value?.toString() ?: "–", "bpm", 16f, 66f, 34f, RED)
        val values = d.heartToday.map { it.value }
        text("Range today", w - 16f, 28f, 12f, LABEL, align = Paint.Align.RIGHT)
        text(if (values.isEmpty()) "–" else "${values.min()} – ${values.max()}", w - 16f, 52f, 16f, Color.WHITE, true, Paint.Align.RIGHT)
        if (values.size < 2) { text("Not enough readings today", 16f, h - 16f, 12f, LABEL); return }
        val pts = values.takeLast(48)
        val lo = pts.min().toFloat(); val span = max(1f, pts.max() - lo)
        val top = 82f; val bottom = h - 14f
        val path = Path()
        pts.forEachIndexed { i, v ->
            val x = 16f + (w - 32f) * i / (pts.size - 1)
            val y = bottom - (v - lo) / span * (bottom - top)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f
        paint.color = RED; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, paint)
        val last = pts.last()
        paint.style = Paint.Style.FILL
        c.drawCircle(w - 16f, bottom - (last - lo) / span * (bottom - top), 4.5f, paint)
    }

    private fun checklist(d: Snapshot) {
        card()
        val row = h / 6f
        text("Today · ${d.done} of ${d.planned}", 16f, row * 0.5f + 5f, 13f, Color.WHITE)
        if (d.tasks.isEmpty()) { text("Nothing planned today", 16f, row * 1.5f + 5f, 14f, LABEL); return }
        d.tasks.forEachIndexed { i, t ->
            val cy = row * (i + 1.5f)
            paint.reset(); paint.isAntiAlias = true
            val isNext = !t.done && d.tasks.indexOfFirst { !it.done } == i
            if (t.done) { paint.color = GREEN; c.drawCircle(25f, cy, 9f, paint) }
            else { paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f; paint.color = if (isNext) LIME else Color.parseColor("#48484A"); c.drawCircle(25f, cy, 8f, paint) }
            if (t.done) {
                paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f; paint.color = Color.BLACK; paint.strokeCap = Paint.Cap.ROUND
                c.drawLine(21f, cy, 24f, cy + 3f, paint); c.drawLine(24f, cy + 3f, 29.5f, cy - 3f, paint)
            }
            val label = if (t.done) t.title else "${t.title} · ${t.time}"
            text(label, 44f, cy + 5f, 14f, if (t.done) LABEL else Color.WHITE, strike = t.done)
        }
    }

    private fun reading(label: String, value: String?, unit: String, color: Int) {
        card()
        text(label, 14f, 24f, 11f, LABEL)
        number(value ?: "–", unit, 14f, h - 14f, min(28f, h * 0.42f), color)
    }

    private fun quick() {
        card()
        val items = listOf("Measure", "Sync", "Find watch", "Reminder")
        val pad = 12f; val gap = 10f
        val bw = (w - pad * 2 - gap * 3) / 4f
        items.forEachIndexed { i, label ->
            val x = pad + i * (bw + gap)
            paint.reset(); paint.isAntiAlias = true; paint.color = RAISED
            c.drawRoundRect(x, pad, x + bw, h - pad, 16f, 16f, paint)
            val cx = x + bw / 2; val cy = h / 2 - 8f
            when (i) {
                0 -> glyphHeart(cx, cy, RED)
                1 -> glyphSync(cx, cy, LIME)
                2 -> glyphWatch(cx, cy, BLUE)
                else -> glyphPlus(cx, cy, LAVENDER)
            }
            text(label, cx, h / 2 + 24f, 11f, Color.WHITE, align = Paint.Align.CENTER)
        }
    }

    private fun glyphHeart(cx: Float, cy: Float, color: Int) {
        val p = Path().apply {
            moveTo(cx, cy + 10f)
            cubicTo(cx - 16f, cy - 2f, cx - 9f, cy - 14f, cx, cy - 6f)
            cubicTo(cx + 9f, cy - 14f, cx + 16f, cy - 2f, cx, cy + 10f)
            close()
        }
        paint.reset(); paint.isAntiAlias = true; paint.color = color; c.drawPath(p, paint)
    }

    private fun glyphSync(cx: Float, cy: Float, color: Int) {
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.color = color; paint.strokeCap = Paint.Cap.ROUND
        c.drawArc(RectF(cx - 10f, cy - 10f, cx + 10f, cy + 10f), -60f, 280f, false, paint)
        paint.style = Paint.Style.FILL
        c.drawPath(Path().apply { moveTo(cx + 5f, cy - 15f); lineTo(cx + 14f, cy - 8f); lineTo(cx + 3f, cy - 6f); close() }, paint)
    }

    private fun glyphWatch(cx: Float, cy: Float, color: Int) {
        paint.reset(); paint.isAntiAlias = true; paint.color = color
        c.drawRoundRect(cx - 6f, cy - 15f, cx + 6f, cy + 15f, 3f, 3f, paint)
        c.drawRoundRect(cx - 10f, cy - 9f, cx + 10f, cy + 9f, 6f, 6f, paint)
        paint.color = RAISED; c.drawCircle(cx, cy, 3.5f, paint)
    }

    private fun glyphPlus(cx: Float, cy: Float, color: Int) {
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = 3.5f; paint.color = color; paint.strokeCap = Paint.Cap.ROUND
        c.drawLine(cx - 10f, cy, cx + 10f, cy, paint); c.drawLine(cx, cy - 10f, cx, cy + 10f, paint)
    }
}
