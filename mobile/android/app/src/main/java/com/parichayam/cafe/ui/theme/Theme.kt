package com.parichayam.cafe.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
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
// These never change with the theme: use them for brand art (splash, logo, map pins).
val BrandForest = Color(0xFF0F3D2A)
val ForestDark = Color(0xFF082117)
val ForestSoft = Color(0xFF17583B)
val Gold = Color(0xFFC9A84C)
val GoldLight = Color(0xFFF0D58C)
val GoldDark = Color(0xFF9E7D2E)
val VegGreen = Color(0xFF16A34A)
val NonVegRed = Color(0xFFDC2626)

/** The two looks customers can pick in Profile → Theme. */
enum class AppTheme(val label: String) { WHITE("White"), GREEN("Green") }

/** Colours that change with the theme. Screens read them through the getters below. */
@Immutable
data class Palette(
    val isGreen: Boolean,
    val accent: Color,      // brand text, icons, selected states (old "Forest")
    val fill: Color,        // filled brand buttons and bars
    val onFill: Color,      // text/icons on [fill]
    val hero: Color,        // big brand cards and headers with white text
    val card: Color,        // cards, sheets, bars (white in the White theme)
    val canvas: Color,      // page behind cards
    val ink: Color,
    val muted: Color,
    val hairline: Color,
    val tint: Color,        // selected chips, soft highlights
    val parchment: Color,   // image placeholders, soft fills
)

private val WhitePalette = Palette(
    isGreen = false, accent = BrandForest, fill = BrandForest, onFill = Color.White, hero = BrandForest,
    card = Color.White, canvas = Color(0xFFF6F7F6), ink = Color(0xFF1C1C1C), muted = Color(0xFF696969),
    hairline = Color(0xFFE8E8E8), tint = Color(0xFFE9F3EE), parchment = Color(0xFFF1F3F2),
)

// Same deep forest green and gold as the splash and login screens.
private val GreenPalette = Palette(
    isGreen = true, accent = GoldLight, fill = Gold, onFill = ForestDark, hero = ForestDark,
    card = Color(0xFF174A34), canvas = BrandForest, ink = Color(0xFFF7F3E8), muted = Color(0xFFB4C7BB),
    hairline = Color(0xFF2B5E46), tint = Color(0xFF235B41), parchment = Color(0xFF1E5139),
)

val LocalPalette = staticCompositionLocalOf { WhitePalette }

/** Current theme and a way to change it, provided once at the app root. */
class ThemeController(val theme: AppTheme, val set: (AppTheme) -> Unit)
val LocalThemeController = staticCompositionLocalOf { ThemeController(AppTheme.WHITE) {} }

val Forest: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent
val BrandFill: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.fill
val OnBrandFill: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.onFill
val HeroGreen: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.hero
val CardColor: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.card
val Canvas: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.canvas
val Cream: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.card
val Ink: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ink
val Muted: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.muted
val Hairline: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.hairline
val GreenTint: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.tint
val Parchment: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.parchment

private fun schemeFor(p: Palette) = if (!p.isGreen) lightColorScheme(
    primary = BrandForest, onPrimary = Color.White,
    primaryContainer = p.tint, onPrimaryContainer = ForestDark,
    secondary = GoldDark, onSecondary = Color.White,
    secondaryContainer = p.tint, onSecondaryContainer = BrandForest,
    tertiary = ForestSoft, onTertiary = Color.White,
    background = Color.White, onBackground = p.ink,
    surface = Color.White, onSurface = p.ink,
    surfaceVariant = p.canvas, onSurfaceVariant = p.muted,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = p.canvas, surfaceContainerHigh = Color(0xFFF0F1F0), surfaceContainerHighest = Color(0xFFEAECEB),
    outline = Color(0xFFC8CCCA), outlineVariant = p.hairline,
    error = Color(0xFFB3261E), onError = Color.White,
) else darkColorScheme(
    primary = Gold, onPrimary = ForestDark,
    primaryContainer = p.tint, onPrimaryContainer = GoldLight,
    secondary = GoldLight, onSecondary = ForestDark,
    secondaryContainer = p.tint, onSecondaryContainer = GoldLight,
    tertiary = GoldLight, onTertiary = ForestDark,
    background = BrandForest, onBackground = p.ink,
    surface = BrandForest, onSurface = p.ink,
    surfaceVariant = p.card, onSurfaceVariant = p.muted,
    surfaceContainerLowest = BrandForest, surfaceContainerLow = p.card,
    surfaceContainer = p.card, surfaceContainerHigh = Color(0xFF1C543B), surfaceContainerHighest = Color(0xFF225E43),
    inverseSurface = Color(0xFFF7F3E8), inverseOnSurface = ForestDark,
    outline = Color(0xFF5E8A74), outlineVariant = p.hairline,
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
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

/** White (photo-first, the default) or Green (deep forest and gold, like the splash screen). */
@Composable
fun ParichayamTheme(theme: AppTheme = AppTheme.WHITE, content: @Composable () -> Unit) {
    val palette = if (theme == AppTheme.GREEN) GreenPalette else WhitePalette
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !palette.isGreen
            isAppearanceLightNavigationBars = !palette.isGreen
        }
    }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = schemeFor(palette), typography = AppTypography, shapes = AppShapes, content = content)
    }
}
