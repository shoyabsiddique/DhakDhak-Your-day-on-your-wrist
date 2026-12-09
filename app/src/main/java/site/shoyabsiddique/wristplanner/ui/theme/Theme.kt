package site.shoyabsiddique.wristplanner.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The three ring colours, and the lime used for buttons and the selected tab. */
object Fit {
    val Red = Color(0xFFFA114F)
    val Green = Color(0xFF92E82A)
    val Blue = Color(0xFF1EEAEF)
    val Lime = Color(0xFFB6F500)
    val Lavender = Color(0xFF8E8CFF)
    val LimeDeep = Color(0xFF1A2608)
    val Card = Color(0xFF1C1C1E)
    val Raised = Color(0xFF2C2C2E)
    val Label = Color(0xFF8E8E93)
}

private val Colors = darkColorScheme(
    primary = Fit.Lime,
    onPrimary = Color(0xFF000000),
    primaryContainer = Fit.LimeDeep,
    onPrimaryContainer = Fit.Lime,
    secondary = Fit.Green,
    onSecondary = Color(0xFF000000),
    secondaryContainer = Fit.Raised,
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = Fit.Blue,
    error = Fit.Red,
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF3A0B17),
    onErrorContainer = Color(0xFFFFD9E2),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Fit.Raised,
    onSurfaceVariant = Fit.Label,
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF111112),
    surfaceContainer = Fit.Card,
    surfaceContainerHigh = Fit.Raised,
    surfaceContainerHighest = Color(0xFF3A3A3C),
    outline = Color(0xFF636366),
    outlineVariant = Color(0xFF38383A),
)

private fun style(size: Int, weight: FontWeight, line: Int) =
    TextStyle(fontFamily = FontFamily.SansSerif, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp)

private val Type = Typography(
    displayLarge = style(34, FontWeight.Bold, 40),
    displayMedium = style(32, FontWeight.Bold, 38),
    headlineLarge = style(28, FontWeight.Bold, 34),
    headlineMedium = style(22, FontWeight.SemiBold, 28),
    titleLarge = style(18, FontWeight.SemiBold, 24),
    titleMedium = style(16, FontWeight.SemiBold, 22),
    bodyLarge = style(16, FontWeight.Normal, 24),
    bodyMedium = style(14, FontWeight.Normal, 20),
    labelLarge = style(14, FontWeight.SemiBold, 20),
    labelMedium = style(12, FontWeight.Medium, 16),
    labelSmall = style(10, FontWeight.Medium, 12),
)

private val Corners = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun WristPlannerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, shapes = Corners, content = content)
}
