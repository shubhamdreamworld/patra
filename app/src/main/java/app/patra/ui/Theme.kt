package app.patra.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.patra.data.ThemeMode

/**
 * Patra's look ("Lagoon"): calm neutrals and one accent, a deep teal. Same shapes and type
 * scale in light and dark.
 */
object Lagoon {
    val AccentDark = Color(0xFF3DD6C3)
    val AccentLight = Color(0xFF00796E)
    val BgDark = Color(0xFF0B0F12)
    val BgLight = Color(0xFFF6F8F9)
    val Warn = Color(0xFFFFB74D)
}

private val Dark = darkColorScheme(
    primary = Lagoon.AccentDark, onPrimary = Color(0xFF00201C), primaryContainer = Color(0xFF0E3B36), onPrimaryContainer = Color(0xFFB4F2E8),
    secondary = Color(0xFF9FC9C3), onSecondary = Color(0xFF0B2420), secondaryContainer = Color(0xFF1C2A2A), onSecondaryContainer = Color(0xFFD3ECE8),
    tertiary = Color(0xFFFFD166), onTertiary = Color(0xFF2E2200),
    background = Lagoon.BgDark, onBackground = Color(0xFFE6EBED),
    surface = Lagoon.BgDark, onSurface = Color(0xFFE6EBED), onSurfaceVariant = Color(0xFF9AA6AC),
    surfaceContainerLowest = Color(0xFF070A0C), surfaceContainerLow = Color(0xFF10151A), surfaceContainer = Color(0xFF141A20),
    surfaceContainerHigh = Color(0xFF1A2129), surfaceContainerHighest = Color(0xFF222A33),
    outline = Color(0xFF3A4651), outlineVariant = Color(0xFF232C35), error = Color(0xFFFF6B7A), onError = Color(0xFF3A0008),
    inversePrimary = Lagoon.AccentLight, inverseSurface = Color(0xFFE6EBED), inverseOnSurface = Color(0xFF151C1F),
)

private val Light = lightColorScheme(
    primary = Lagoon.AccentLight, onPrimary = Color.White, primaryContainer = Color(0xFFCFF3EC), onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A635F), onSecondary = Color.White, secondaryContainer = Color(0xFFE2ECEA), onSecondaryContainer = Color(0xFF06201C),
    tertiary = Color(0xFF8A6100), onTertiary = Color.White,
    background = Lagoon.BgLight, onBackground = Color(0xFF151C1F),
    surface = Lagoon.BgLight, onSurface = Color(0xFF151C1F), onSurfaceVariant = Color(0xFF55636A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF0F4F5), surfaceContainer = Color(0xFFEAEFF1),
    surfaceContainerHigh = Color(0xFFE3E9EB), surfaceContainerHighest = Color(0xFFDCE3E6),
    outline = Color(0xFFB7C3C8), outlineVariant = Color(0xFFDCE3E6), error = Color(0xFFBA1A1A),
    inversePrimary = Lagoon.AccentDark, inverseSurface = Color(0xFF253036), inverseOnSurface = Color(0xFFEAF0F2),
)

private val Type = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.75).sp),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.copy(lineHeight = 24.sp),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.copy(fontWeight = FontWeight.Medium),
    )
}

private val PatraShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun isDark(mode: ThemeMode) = when (mode) {
    ThemeMode.Dark -> true
    ThemeMode.Light -> false
    ThemeMode.System -> isSystemInDarkTheme()
}

@Composable
fun PatraTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isDark(mode)) Dark else Light, typography = Type, shapes = PatraShapes, content = content)
}
