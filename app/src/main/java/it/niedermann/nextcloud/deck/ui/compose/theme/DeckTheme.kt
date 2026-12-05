package it.niedermann.nextcloud.deck.ui.compose.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.niedermann.nextcloud.deck.R

// ---------------------------------------------------------------------------------------------------------------------
// Type: Plus Jakarta Sans (variable font, SIL Open Font License 1.1)
// ---------------------------------------------------------------------------------------------------------------------

@OptIn(ExperimentalTextApi::class)
private fun jakarta(weight: Int) = Font(
    R.font.jakarta,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight))
)

val Jakarta = FontFamily(jakarta(400), jakarta(500), jakarta(600), jakarta(700), jakarta(800))

private val Base = Typography()

private fun TextStyle.jakarta(size: Int, weight: Int, line: Int, spacing: Double = 0.0) = copy(
    fontFamily = Jakarta,
    fontSize = size.sp,
    fontWeight = FontWeight(weight),
    lineHeight = line.sp,
    letterSpacing = spacing.sp
)

val DeckTypography = Typography(
    displayLarge = Base.displayLarge.jakarta(52, 700, 58, -1.5),
    displayMedium = Base.displayMedium.jakarta(44, 700, 50, -1.2),
    displaySmall = Base.displaySmall.jakarta(36, 700, 42, -0.8),
    headlineLarge = Base.headlineLarge.jakarta(30, 700, 36, -0.5),
    headlineMedium = Base.headlineMedium.jakarta(26, 700, 32, -0.4),
    headlineSmall = Base.headlineSmall.jakarta(22, 700, 28, -0.2),
    titleLarge = Base.titleLarge.jakarta(20, 700, 26, -0.2),
    titleMedium = Base.titleMedium.jakarta(17, 650, 23),
    titleSmall = Base.titleSmall.jakarta(15, 650, 21),
    bodyLarge = Base.bodyLarge.jakarta(16, 450, 24),
    bodyMedium = Base.bodyMedium.jakarta(15, 450, 22),
    bodySmall = Base.bodySmall.jakarta(13, 500, 18),
    labelLarge = Base.labelLarge.jakarta(15, 600, 20),
    labelMedium = Base.labelMedium.jakarta(13, 600, 17),
    labelSmall = Base.labelSmall.jakarta(12, 600, 16, 0.2),
)

// ---------------------------------------------------------------------------------------------------------------------
// Colour
// ---------------------------------------------------------------------------------------------------------------------

val LocalDark = staticCompositionLocalOf { false }

/**
 * Status colours, tuned per theme so text in them stays readable on the background and on cards.
 */
object Tone {
    val danger @Composable get() = if (LocalDark.current) Color(0xFFFF6B6B) else Color(0xFFC62828)
    val warning @Composable get() = if (LocalDark.current) Color(0xFFFFB547) else Color(0xFFB45309)
    val info @Composable get() = if (LocalDark.current) Color(0xFF6CB4FF) else Color(0xFF1F6AD1)
    val success @Composable get() = if (LocalDark.current) Color(0xFF5FD68A) else Color(0xFF16803C)
    val neutral @Composable get() = if (LocalDark.current) Color(0xFFA5ABB5) else Color(0xFF5C6068)

    /** Faint lines and empty checkboxes */
    val faint @Composable get() = if (LocalDark.current) Color(0xFF5B616B) else Color(0xFFB9B5AD)
}

/**
 * Icons on filled tones: white is barely readable on the light tones of the dark theme.
 */
val onTone @Composable get() = if (LocalDark.current) Color(0xFF0E1013) else Color.White

/**
 * A soft fill derived from a tone, used behind icons and for pills.
 */
@Composable
fun Color.soft(): Color = copy(alpha = if (LocalDark.current) 0.18f else 0.12f)

/**
 * Colours chosen by users (boards, labels, cards) are arbitrary. This makes them readable as text and icon colour
 * on the current background.
 */
@Composable
fun Color.readable(): Color {
    val dark = LocalDark.current
    val background = if (dark) Color(0xFF16191E) else Color.White
    val target = if (dark) Color.White else Color.Black
    var color = this.copy(alpha = 1f)
    // Mix towards black (light theme) or white (dark theme) until the contrast is sufficient for small text
    repeat(10) {
        if (contrast(color, background) >= 4.5f) return color
        color = lerp(color, target, 0.12f)
    }
    return color
}

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

private fun lerp(from: Color, to: Color, fraction: Float) = Color(
    red = from.red + (to.red - from.red) * fraction,
    green = from.green + (to.green - from.green) * fraction,
    blue = from.blue + (to.blue - from.blue) * fraction,
    alpha = from.alpha
)

private val LightColors = lightColorScheme(
    // Nextcloud blue, darkened so text in it keeps a contrast of at least 4.5:1 on cards
    primary = Color(0xFF0A68A6), onPrimary = Color.White,
    primaryContainer = Color(0xFFD8EBF8), onPrimaryContainer = Color(0xFF00344F),
    secondary = Color(0xFF5C6068), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9E7E1), onSecondaryContainer = Color(0xFF17191C),
    tertiary = Color(0xFF6D3FE0), onTertiary = Color.White,
    background = Color(0xFFF7F6F3), onBackground = Color(0xFF16181B),
    surface = Color(0xFFF7F6F3), onSurface = Color(0xFF16181B),
    surfaceVariant = Color(0xFFEEECE8), onSurfaceVariant = Color(0xFF585D66),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFCFBFA),
    surfaceContainer = Color(0xFFEFEDE9), surfaceContainerHigh = Color(0xFFE8E6E1), surfaceContainerHighest = Color(0xFFE0DDD7),
    outline = Color(0xFFC8C5BE), outlineVariant = Color(0xFFEAE7E1),
    error = Color(0xFFC62828), onError = Color.White,
    errorContainer = Color(0xFFFDE7E7), onErrorContainer = Color(0xFF5F1212),
    inverseSurface = Color(0xFF2A2D31), inverseOnSurface = Color(0xFFF1F2F4), inversePrimary = Color(0xFF7CC3F2),
    scrim = Color.Black,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6CBCF0), onPrimary = Color(0xFF00263D),
    primaryContainer = Color(0xFF0F3651), onPrimaryContainer = Color(0xFFCFE8F8),
    secondary = Color(0xFFA5ABB5), onSecondary = Color(0xFF0E1013),
    secondaryContainer = Color(0xFF252A31), onSecondaryContainer = Color(0xFFE3E6EA),
    tertiary = Color(0xFFB69CFF), onTertiary = Color(0xFF1E0B4F),
    background = Color(0xFF0E1013), onBackground = Color(0xFFF1F2F4),
    surface = Color(0xFF0E1013), onSurface = Color(0xFFF1F2F4),
    surfaceVariant = Color(0xFF1E2228), onSurfaceVariant = Color(0xFFA5ABB5),
    surfaceContainerLowest = Color(0xFF16191E), surfaceContainerLow = Color(0xFF171A1F),
    surfaceContainer = Color(0xFF1E2228), surfaceContainerHigh = Color(0xFF252A31), surfaceContainerHighest = Color(0xFF2D333B),
    outline = Color(0xFF3A3F47), outlineVariant = Color(0xFF262A31),
    error = Color(0xFFFF6B6B), onError = Color(0xFF3B0A0A),
    errorContainer = Color(0xFF4A1515), onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE3E6EA), inverseOnSurface = Color(0xFF16181B), inversePrimary = Color(0xFF0A68A6),
    scrim = Color.Black,
)

val DeckShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * The theme of the Compose based screens. The light / dark decision is taken from the configuration, which follows
 * the app setting (see the night mode handling of the application).
 */
@Composable
fun DeckTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = colors, typography = DeckTypography, shapes = DeckShapes) {
            // Outside of a Surface the default content colour would be black, also in the dark theme
            CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
        }
    }
}
