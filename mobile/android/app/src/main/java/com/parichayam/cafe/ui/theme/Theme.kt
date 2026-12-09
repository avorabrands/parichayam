package com.parichayam.cafe.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.parichayam.cafe.R

// Brand colours from the website. Green leads; gold is for small accents only.
val Forest = Color(0xFF0F3D2A)
val ForestDark = Color(0xFF082117)
val ForestSoft = Color(0xFF17583B)
val Gold = Color(0xFFC9A84C)
val GoldLight = Color(0xFFF0D58C)
val GoldDark = Color(0xFF9E7D2E)

// Clean food-delivery neutrals.
val Cream = Color(0xFFFFFFFF)          // kept for older call sites: now plain white
val Parchment = Color(0xFFF1F3F2)      // image placeholders, soft fills
val Canvas = Color(0xFFF6F7F6)         // grey page behind white cards
val Ink = Color(0xFF1C1C1C)
val Muted = Color(0xFF696969)
val Hairline = Color(0xFFE8E8E8)
val GreenTint = Color(0xFFE9F3EE)      // selected chips, soft highlights
val VegGreen = Color(0xFF16A34A)
val NonVegRed = Color(0xFFDC2626)

private val LightColors = lightColorScheme(
    primary = Forest, onPrimary = Color.White,
    primaryContainer = GreenTint, onPrimaryContainer = ForestDark,
    secondary = GoldDark, onSecondary = Color.White,
    secondaryContainer = GreenTint, onSecondaryContainer = Forest,
    tertiary = ForestSoft, onTertiary = Color.White,
    background = Color.White, onBackground = Ink,
    surface = Color.White, onSurface = Ink,
    surfaceVariant = Canvas, onSurfaceVariant = Muted,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Canvas, surfaceContainerHigh = Color(0xFFF0F1F0), surfaceContainerHighest = Color(0xFFEAECEB),
    outline = Color(0xFFC8CCCA), outlineVariant = Hairline,
    error = Color(0xFFB3261E), onError = Color.White,
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(
    R.font.inter, FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Inter: the app's single UI typeface. */
val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700), inter(800))

/** Cinzel: only for the "PARICHAYAM" wordmark on the splash and login screens. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Cinzel = FontFamily(
    Font(R.font.cinzel, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.cinzel, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.cinzel, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(900))),
)

private fun t(size: Int, weight: Int, line: Double = 1.4, tracking: Double = 0.0) = TextStyle(
    fontFamily = Inter, fontWeight = FontWeight(weight), fontSize = size.sp,
    lineHeight = (size * line).sp, letterSpacing = tracking.em,
)

/** Readable type: body text is 16sp; headings are tight and bold, like modern delivery apps. */
val AppTypography = Typography(
    displayLarge = t(40, 800, 1.1, -0.02), displayMedium = t(34, 800, 1.12, -0.02), displaySmall = t(30, 800, 1.15, -0.02),
    headlineLarge = t(28, 800, 1.18, -0.015), headlineMedium = t(24, 800, 1.2, -0.01), headlineSmall = t(20, 700, 1.25, -0.01),
    titleLarge = t(19, 700, 1.3, -0.005), titleMedium = t(16, 600, 1.35), titleSmall = t(15, 600, 1.35),
    bodyLarge = t(16, 400, 1.5), bodyMedium = t(15, 400, 1.45), bodySmall = t(13, 400, 1.45),
    labelLarge = t(15, 600, 1.3), labelMedium = t(13, 500, 1.3), labelSmall = t(12, 500, 1.3, 0.01),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

/** Always light: a white, photo-first layout reads best for food. */
@Composable
fun ParichayamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, typography = AppTypography, shapes = AppShapes, content = content)
}
