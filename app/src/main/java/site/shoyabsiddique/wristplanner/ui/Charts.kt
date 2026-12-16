package site.shoyabsiddique.wristplanner.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.ui.theme.Fit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Closest zoom: this many points or bars across the chart. */
private const val CLOSEST_LINE = 6f
private const val CLOSEST_BARS = 4f

/**
 * The gestures shared by the charts: tap or slide to read a point, pinch or double tap to zoom, slide
 * to move along a zoomed chart. Up and down is left to the page, which keeps scrolling.
 *
 * [indexAt] turns a fraction of the whole chart into the point there. [read] describes a point and
 * [edge] names a side of a zoomed chart, given as a fraction too. [key] starts the chart afresh when it changes.
 */
@Composable
internal fun Interactive(
    key: Any?,
    count: Int,
    narrowest: Float,
    height: Dp,
    indexAt: (Float) -> Int,
    read: (Int) -> String,
    edge: (Float) -> String,
    labels: List<String>,
    modifier: Modifier = Modifier,
    draw: DrawScope.(ChartWindow, Int?) -> Unit,
) {
    var window by remember(key) { mutableStateOf(ChartWindow()) }
    var selected by remember(key) { mutableIntStateOf(-1) }
    val chosen = selected.takeIf { it in 0 until count }

    Column(modifier) {
        if (chosen != null) {
            Text(read(chosen), style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(bottom = 6.dp))
        }
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .pointerInput(key, count) {
                    detectTapGestures(
                        onDoubleTap = { at ->
                            window = if (window.zoomed) ChartWindow() else window.zoom(3f, at.x / size.width, narrowest)
                        },
                        onTap = { at -> selected = indexAt(window.at(at.x / size.width)) },
                    )
                }
                .pointerInput(key, count) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var total = Offset.Zero
                        var sliding = false
                        var pinched = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.filter { it.pressed }
                            if (fingers.isEmpty()) break
                            if (fingers.size > 1) {
                                pinched = true
                                val middle = event.calculateCentroid().x / size.width
                                window = window.zoom(event.calculateZoom(), middle, narrowest)
                                    .pan(-event.calculatePan().x / size.width)
                                event.changes.forEach { it.consume() }
                            } else if (!pinched) {
                                val finger = fingers.first()
                                val moved = finger.positionChange()
                                total += moved
                                if (!sliding) {
                                    // A mostly vertical drag is the page scrolling.
                                    if (abs(total.y) > viewConfiguration.touchSlop && abs(total.y) > abs(total.x)) break
                                    sliding = abs(total.x) > viewConfiguration.touchSlop
                                }
                                if (sliding) {
                                    if (window.zoomed) window = window.pan(-moved.x / size.width)
                                    else selected = indexAt(window.at(finger.position.x / size.width))
                                    finger.consume()
                                }
                            }
                        }
                    }
                },
        ) { draw(window, chosen) }
        val shown = if (window.zoomed) listOf(edge(window.low), edge(window.high)) else labels
        if (shown.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                shown.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Fit.Label, maxLines = 1) }
            }
        }
    }
}

/** A line through [values], evenly spaced, with a dot on the newest one. */
@Composable
fun LineChart(values: List<Float>, color: Color, read: (Int) -> String, edge: (Int) -> String, key: Any? = null, height: Dp = 80.dp) {
    val last = values.lastIndex
    Interactive(
        key, values.size, CLOSEST_LINE / values.size, height,
        indexAt = { (it * last).roundToInt().coerceIn(0, last) },
        read = read, edge = { edge((it * last).roundToInt().coerceIn(0, last)) }, labels = emptyList(),
    ) { window, chosen ->
        // Only what is on screen, and the point just beyond each side, sets the scale.
        val from = floor(window.low * last).toInt().coerceIn(0, last)
        val to = ceil(window.high * last).toInt().coerceIn(0, last)
        val seen = values.subList(from, to + 1)
        val min = seen.min()
        val span = (seen.max() - min).coerceAtLeast(1f)
        val inset = 6.dp.toPx()
        fun point(i: Int) = Offset(
            (i / last.toFloat() - window.low) / window.width * size.width,
            size.height - inset - (values[i] - min) / span * (size.height - 2 * inset),
        )
        clipRect(left = -inset, right = size.width + inset) {
            val path = Path().apply {
                moveTo(point(from).x, point(from).y)
                for (i in from + 1..to) lineTo(point(i).x, point(i).y)
            }
            drawPath(path, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(color, radius = 4.dp.toPx(), center = point(last))
            if (chosen != null) {
                val at = point(chosen)
                drawLine(Color.White.copy(alpha = 0.4f), Offset(at.x, 0f), Offset(at.x, size.height), strokeWidth = 1.dp.toPx())
                drawCircle(Color.White, radius = 5.dp.toPx(), center = at)
                drawCircle(color, radius = 3.dp.toPx(), center = at)
            }
        }
    }
}

/**
 * One bar per value, the tallest on screen filling the height. A value of 0 or less shows as [empty],
 * and [share] is how much of its slot a bar takes.
 */
@Composable
fun BarChart(
    values: List<Float>,
    color: Color,
    read: (Int) -> String,
    edge: (Int) -> String,
    key: Any? = null,
    height: Dp = 80.dp,
    share: Float = 0.6f,
    corner: Dp? = 4.dp,
    empty: Color? = null,
    labels: List<String> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val count = values.size
    Interactive(
        key, count, CLOSEST_BARS / count, height,
        indexAt = { (it * count).toInt().coerceIn(0, count - 1) },
        read = read, edge = { edge((it * count).toInt().coerceIn(0, count - 1)) }, labels = labels, modifier = modifier,
    ) { window, chosen ->
        val from = floor(window.low * count).toInt().coerceIn(0, count - 1)
        val to = ceil(window.high * count).toInt().coerceIn(1, count)
        val top = values.subList(from, to).max().coerceAtLeast(1f)
        val slot = size.width / (count * window.width)
        val bar = slot * share
        clipRect {
            for (i in from until to) {
                val value = values[i]
                val x = (i / count.toFloat() - window.low) / window.width * size.width + (slot - bar) / 2
                // Empty slots get a faint stub so the axis still reads.
                val tall = if (value <= 0f && empty != null) 3.dp.toPx()
                else (value / top * size.height).coerceAtLeast(if (empty != null) 4.dp.toPx() else 0f)
                val fill = if (i == chosen) Color.White else if (value <= 0f && empty != null) empty else color
                drawRoundRect(
                    fill,
                    topLeft = Offset(x, size.height - tall),
                    size = Size(bar, tall),
                    cornerRadius = CornerRadius(corner?.toPx() ?: (bar / 2)),
                )
            }
        }
    }
}
