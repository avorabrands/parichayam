package com.parichayam.cafe.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parichayam.cafe.R

// Brand palette from the website
val Forest = Color(0xFF0F3D2A)
val ForestDark = Color(0xFF082117)
val ForestSoft = Color(0xFF17583B)
val Gold = Color(0xFFC9A84C)
val GoldLight = Color(0xFFF0D58C)
val GoldDark = Color(0xFF9E7D2E)
val Cream = Color(0xFFFBF6E9)
val Parchment = Color(0xFFF2E8CE)
val Ink = Color(0xFF17241C)
val Muted = Color(0xFF5B6B60)
val VegGreen = Color(0xFF16A34A)
val NonVegRed = Color(0xFFDC2626)

private val LightColors = lightColorScheme(
    primary = Forest, onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E7DB), onPrimaryContainer = ForestDark,
    secondary = GoldDark, onSecondary = Color.White,
    secondaryContainer = GoldLight, onSecondaryContainer = Color(0xFF3A2C05),
    tertiary = ForestSoft, onTertiary = Color.White,
    background = Cream, onBackground = Ink,
    surface = Cream, onSurface = Ink,
    surfaceVariant = Parchment, onSurfaceVariant = Muted,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFFFBF2), surfaceContainerHigh = Color(0xFFF7EFDB), surfaceContainerHighest = Parchment,
    outline = Color(0xFFADB9B0), outlineVariant = Color(0xFFE4DCC6),
    error = Color(0xFFB3261E), onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = Gold, onPrimary = ForestDark,
    primaryContainer = ForestSoft, onPrimaryContainer = GoldLight,
    secondary = GoldLight, onSecondary = ForestDark,
    secondaryContainer = Color(0xFF3B3216), onSecondaryContainer = GoldLight,
    tertiary = Color(0xFF8FD1A8), onTertiary = ForestDark,
    background = ForestDark, onBackground = Color(0xFFF1EBDD),
    surface = ForestDark, onSurface = Color(0xFFF1EBDD),
    surfaceVariant = Color(0xFF1C3A2B), onSurfaceVariant = Color(0xFFB7C6BA),
    surfaceContainerLowest = Color(0xFF051510), surfaceContainerLow = Color(0xFF0E2A1D),
    surfaceContainer = Color(0xFF113022), surfaceContainerHigh = Color(0xFF163829), surfaceContainerHighest = Color(0xFF1C4231),
    outline = Color(0xFF5E7A68), outlineVariant = Color(0xFF26473A),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Cinzel = FontFamily(
    Font(R.font.cinzel, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.cinzel, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.cinzel, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(900))),
)

val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

private fun p(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = (size * 1.45).toInt()) =
    TextStyle(fontFamily = Poppins, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private fun c(size: Int, weight: FontWeight = FontWeight.Bold) =
    TextStyle(fontFamily = Cinzel, fontWeight = weight, fontSize = size.sp, lineHeight = (size * 1.18).sp, letterSpacing = 0.2.sp)

/** Large, readable type: body text is 16sp. */
val AppTypography = Typography(
    displayLarge = c(44, FontWeight.Black), displayMedium = c(38, FontWeight.Black), displaySmall = c(32),
    headlineLarge = c(30), headlineMedium = c(26), headlineSmall = c(22),
    titleLarge = p(20, FontWeight.SemiBold), titleMedium = p(17, FontWeight.SemiBold), titleSmall = p(15, FontWeight.SemiBold),
    bodyLarge = p(16), bodyMedium = p(15), bodySmall = p(13),
    labelLarge = p(15, FontWeight.SemiBold), labelMedium = p(13, FontWeight.Medium), labelSmall = p(12, FontWeight.Medium),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun ParichayamTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = AppTypography, shapes = AppShapes, content = content)
}
