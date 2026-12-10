package site.shoyabsiddique.wristplanner.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import site.shoyabsiddique.wristplanner.ui.theme.Fit

/** Three concentric rings, outermost first. Each value is a share of its goal; more than 1 still shows a full ring. */
@Composable
fun ActivityRings(outer: Float, middle: Float, inner: Float, size: Dp, stroke: Dp = size / 9) {
    val progress = listOf(outer, middle, inner).map { value ->
        val animated = remember { Animatable(0f) }
        LaunchedEffect(value) { animated.animateTo(value.coerceIn(0f, 1f), tween(900)) }
        animated.value
    }
    val colors = listOf(Fit.Red, Fit.Green, Fit.Blue)
    Canvas(Modifier.size(size)) {
        val width = stroke.toPx()
        colors.forEachIndexed { index, color ->
            val inset = index * (width + 1.5.dp.toPx()) + width / 2
            val box = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val corner = Offset(inset, inset)
            drawArc(color.copy(alpha = 0.22f), 0f, 360f, false, corner, box, style = Stroke(width))
            if (progress[index] > 0f) {
                drawArc(color, -90f, 360f * progress[index], false, corner, box, style = Stroke(width, cap = StrokeCap.Round))
            }
        }
    }
}

/** One ring with its score in the middle, drawn like the activity rings. */
@Composable
fun ScoreRing(share: Float, label: String, color: Color, size: Dp) {
    val animated = remember { Animatable(0f) }
    LaunchedEffect(share) { animated.animateTo(share.coerceIn(0f, 1f), tween(900)) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val width = this.size.width / 9
            val box = Size(this.size.width - width, this.size.height - width)
            val corner = Offset(width / 2, width / 2)
            drawArc(color.copy(alpha = 0.22f), 0f, 360f, false, corner, box, style = Stroke(width))
            if (animated.value > 0f) {
                drawArc(color, -90f, 360f * animated.value, false, corner, box, style = Stroke(width, cap = StrokeCap.Round))
            }
        }
        Text(label, style = MaterialTheme.typography.displayLarge, color = Color.White)
    }
}

/** A rounded bar filled to [share]. */
@Composable
fun ShareBar(share: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Fit.Raised)) {
        if (share > 0f) Box(Modifier.fillMaxWidth(share.coerceAtMost(1f)).height(8.dp).clip(CircleShape).background(color))
    }
}

/** A value with a small unit beside it, like "6.58 MI". */
@Composable
fun BigNumber(value: String, unit: String, color: Color, size: Int = 28) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontSize = size.sp, fontWeight = FontWeight.Bold, color = color)) { append(value) }
            if (unit.isNotEmpty()) withStyle(SpanStyle(fontSize = (size * 0.5f).sp, fontWeight = FontWeight.Bold, color = color)) { append(" ${unit.uppercase()}") }
        },
        maxLines = 1,
    )
}

/** Thin bars like the hourly charts in Fitness. [values] has one entry per slot; the tallest fills the height. */
@Composable
fun MiniBars(values: List<Float>, color: Color, modifier: Modifier = Modifier, labels: List<String> = listOf("12 AM", "6 AM", "12 PM", "6 PM")) {
    Column(modifier) {
        val top = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val slot = size.width / values.size
            val bar = slot * 0.42f
            values.forEachIndexed { index, value ->
                val x = index * slot + (slot - bar) / 2
                // Empty hours get a faint stub so the axis still reads.
                val tall = if (value <= 0f) 3.dp.toPx() else (value / top * size.height).coerceAtLeast(4.dp.toPx())
                drawRoundRect(
                    if (value <= 0f) Color(0xFF3A3A3C) else color,
                    topLeft = Offset(x, size.height - tall),
                    size = Size(bar, tall),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(bar / 2),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Fit.Label, maxLines = 1) }
        }
    }
}

/** Big bold screen title with a small line under it and an optional round button on the right. */
@Composable
fun ScreenTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.displayLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        }
        trailing()
    }
}

/** The round button at the top right. It shows the watch state with a small coloured dot. */
@Composable
fun WatchBubble(connected: Boolean, icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Fit.Raised).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = "Watch settings", tint = Color.White, modifier = Modifier.size(24.dp))
        Box(
            Modifier.align(Alignment.TopEnd).padding(7.dp).size(10.dp).background(Color.Black, CircleShape).padding(2.dp)
                .background(if (connected) Fit.Green else Fit.Red, CircleShape),
        )
    }
}

class TabItem(val label: String, val icon: @Composable (Color) -> Unit)

/** The rounded bar floating above the content. The chosen tab sits in a lime tinted pill. */
@Composable
fun FloatingTabBar(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(36.dp)).background(Color(0xFF1C1C1E)).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val on = index == selected
                val tint = if (on) Fit.Lime else Color.White
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(30.dp))
                        .background(if (on) Color(0xFF2A3A0C) else Color.Transparent)
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    item.icon(tint)
                    Text(item.label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
                }
            }
        }
    }
}

/** A tiny copy of the rings, used as the Summary tab icon. */
@Composable
fun RingsIcon(tint: Color) {
    Canvas(Modifier.size(26.dp)) {
        val width = 2.6.dp.toPx()
        listOf(0f, 1f, 2f).forEach { step ->
            val inset = step * (width + 0.8.dp.toPx()) + width / 2
            drawArc(
                tint.copy(alpha = if (step == 0f) 1f else 0.85f), 0f, 360f, false, Offset(inset, inset),
                Size(size.width - inset * 2, size.height - inset * 2), style = Stroke(width),
            )
        }
    }
}
