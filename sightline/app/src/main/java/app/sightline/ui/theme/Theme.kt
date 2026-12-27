package app.sightline.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import app.sightline.data.DisplayMode

data class SightlinePalette(
    val accent: Color,
    val accentBright: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val sunGold: Color,
    val moonSilver: Color,
    val surfaceGlass: Color,
    val surfaceSolid: Color,
    val surfaceChip: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val skyTop: Color,
    val skyBottom: Color,
    val ridgeFills: List<Color>,
    val ridgeStrokes: List<Color>,
    val isLightContrast: Boolean = false,
)

val DarkGlassPalette = SightlinePalette(
    accent = Color(0xFF3898FF),
    accentBright = Color(0xFF70BAFF),
    success = Color(0xFF34D399),
    warning = Color(0xFFF59E0B),
    danger = Color(0xFFFB7185),
    sunGold = Color(0xFFFFCA3A),
    moonSilver = Color(0xFFD8E6FF),
    surfaceGlass = Color(0xCC111720),
    surfaceSolid = Color(0xF2121821),
    surfaceChip = Color(0xCC19222E),
    border = Color(0x33FFFFFF),
    textPrimary = Color(0xFFF5F8FC),
    textSecondary = Color(0xFFB3C0CF),
    textTertiary = Color(0xFF7D8C9E),
    skyTop = Color(0xFF0A1424),
    skyBottom = Color(0xFF1F3852),
    ridgeFills = listOf(
        Color(0xFF1D344A), // Band 0: Ultra-far
        Color(0xFF192C3F), // Band 1: Far
        Color(0xFF152536), // Band 2: Mid
        Color(0xFF111D2B), // Band 3: Near
        Color(0xFF0B131D), // Band 4: Foreground
    ),
    ridgeStrokes = listOf(
        Color(0xAA78B6E8),
        Color(0xBB8CC6F4),
        Color(0xCCA4D6FC),
        Color(0xDDC0E4FF),
        Color(0xFFE0F2FF),
    ),
)

val SunlightContrastPalette = SightlinePalette(
    accent = Color(0xFF0057D9),
    accentBright = Color(0xFF1B74FF),
    success = Color(0xFF0A7D4F),
    warning = Color(0xFFB85600),
    danger = Color(0xFFC81E3A),
    sunGold = Color(0xFFD97706),
    moonSilver = Color(0xFF475569),
    surfaceGlass = Color(0xEBFAFBFD),
    surfaceSolid = Color(0xFFFDFEFF),
    surfaceChip = Color(0xEBF1F5F9),
    border = Color(0x440F172A),
    textPrimary = Color(0xFF0A0F18),
    textSecondary = Color(0xFF334155),
    textTertiary = Color(0xFF64748B),
    skyTop = Color(0xFFE8F1FA),
    skyBottom = Color(0xFFFFFFFF),
    ridgeFills = listOf(
        Color(0xFFCFDCE8),
        Color(0xFFB6C8DA),
        Color(0xFF97B0C7),
        Color(0xFF7492AE),
        Color(0xFF4C6A87),
    ),
    ridgeStrokes = listOf(
        Color(0xFF334155),
        Color(0xFF1E293B),
        Color(0xFF0F172A),
        Color(0xFF090E1A),
        Color(0xFF020617),
    ),
    isLightContrast = true,
)

val NightRedPalette = SightlinePalette(
    accent = Color(0xFFE53935),
    accentBright = Color(0xFFFF6659),
    success = Color(0xFFD32F2F),
    warning = Color(0xFFFF5252),
    danger = Color(0xFFFF1744),
    sunGold = Color(0xFFEF5350),
    moonSilver = Color(0xFFE57373),
    surfaceGlass = Color(0xD9160505),
    surfaceSolid = Color(0xF5140404),
    surfaceChip = Color(0xD9240808),
    border = Color(0x44FF5252),
    textPrimary = Color(0xFFFFB4B4),
    textSecondary = Color(0xFFCC6B6B),
    textTertiary = Color(0xFF8C4242),
    skyTop = Color(0xFF080101),
    skyBottom = Color(0xFF1A0505),
    ridgeFills = listOf(
        Color(0xFF280808),
        Color(0xFF210606),
        Color(0xFF1B0505),
        Color(0xFF140303),
        Color(0xFF0D0202),
    ),
    ridgeStrokes = listOf(
        Color(0x99B71C1C),
        Color(0xB3D32F2F),
        Color(0xCCE53935),
        Color(0xE6F44336),
        Color(0xFFFF6E6E),
    ),
)

val LocalSightlinePalette = staticCompositionLocalOf { DarkGlassPalette }

fun paletteFor(mode: DisplayMode): SightlinePalette = when (mode) {
    DisplayMode.STANDARD -> DarkGlassPalette
    DisplayMode.SUNLIGHT -> SunlightContrastPalette
    DisplayMode.NIGHT_RED -> NightRedPalette
}

@Composable
fun SightlineTheme(
    displayMode: DisplayMode = DisplayMode.STANDARD,
    content: @Composable () -> Unit,
) {
    val palette = paletteFor(displayMode)
    val colorScheme = if (palette.isLightContrast) {
        lightColorScheme(
            primary = palette.accent,
            secondary = palette.accentBright,
            background = palette.surfaceSolid,
            surface = palette.surfaceSolid,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            outline = palette.border,
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            secondary = palette.accentBright,
            background = palette.surfaceSolid,
            surface = palette.surfaceSolid,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            outline = palette.border,
        )
    }
    CompositionLocalProvider(LocalSightlinePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
