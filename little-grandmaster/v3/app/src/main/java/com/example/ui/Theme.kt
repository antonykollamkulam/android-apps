package com.example.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

/** True when the device asks animations to stop. Glow and confetti check this. */
val LocalReduceMotion = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * v3 design tokens (PLAN.md §1). Property names from v2 are kept so every screen picks up the new palette; values are
 * read through [dark] (a snapshot state), so switching the scheme recomposes the whole app.
 */
object Kid {
    var dark by mutableStateOf(false)
    private fun c(light: Long, darkV: Long) = if (dark) Color(darkV) else Color(light)

    val bg get() = c(0xFFF7FAFF, 0xFF0F1628)
    val bg2 get() = c(0xFFEEF3FB, 0xFF0C1322)
    val ink get() = c(0xFF1F2A44, 0xFFEEF2FA)
    val soft get() = c(0xFF56627C, 0xFFAEB8CC)
    val primary get() = c(0xFF2F7347, 0xFF7FD39B)
    val green get() = c(0xFF3F8F5A, 0xFF5DBA7D)
    val meadow get() = c(0xFF3F8F5A, 0xFF5DBA7D)
    val meadowStrong get() = c(0xFF2F7347, 0xFF7FD39B)
    val hero get() = c(0xFF3F8F5A, 0xFF24603B)
    val orange get() = c(0xFFC24E17, 0xFFFF9A62)
    val sky get() = c(0xFF2F6FD6, 0xFF7AA7F0)
    val skyTint get() = c(0xFFDDEBFF, 0xFF1F2C4D)
    val pink get() = c(0xFFE5484D, 0xFFFF6B6F)
    val ruby get() = c(0xFFE5484D, 0xFFFF6B6F)
    val gold get() = c(0xFFFFC83D, 0xFFFFD25E)
    val onGold = Color(0xFF5A3D00)
    val card get() = c(0xFFFFFFFF, 0xFF18213A)
    val card2 get() = c(0xFFF1F5FB, 0xFF202B48)
    val line get() = c(0xFFE3E8F0, 0xFF2A3656)
    val locked get() = c(0xFFE3E8F0, 0xFF2A3656)
    val lockedInk get() = c(0xFF5A6680, 0xFF9AA5BC)   // UI-28: 4.7:1 on the locked fill (was 2.5:1)
    val rail get() = c(0xFFFFFFFF, 0xFF141C31)
    val onAccent = Color.White
    val unitColors = listOf(Color(0xFF2F6FD6), Color(0xFFC24E17), Color(0xFF7356D9), Color(0xFF2F7347), Color(0xFFAD3F8C))

    /** Pastel card colours from v2 screens: kept in light mode, blended into the surface in dark mode. */
    fun tint(c: Color): Color = if (dark) lerp(c, card, 0.86f) else c
    val radius = RoundedCornerShape(24.dp)
    val radiusSmall = RoundedCornerShape(16.dp)
}

/** One accent + tint per tab (PLAN.md tokens). */
enum class TabColors(val accent: Long, val tint: Long, val darkTint: Long) {
    HOME(0xFF2F7347, 0xFFE3F3E8, 0xFF1C3326), LEARN(0xFF2F6FD6, 0xFFDDEBFF, 0xFF1F2C4D), PUZZLES(0xFF7356D9, 0xFFECE7FF, 0xFF2A2450),
    PLAY(0xFFC24E17, 0xFFFFE7DA, 0xFF3A2418), MASTERS(0xFFAD3F8C, 0xFFF8E2F1, 0xFF3A1F33);
    val color get() = if (Kid.dark) lerp(Color(accent), Color.White, 0.35f) else Color(accent)
    val tintColor get() = Color(if (Kid.dark) darkTint else tint)
}

val Fredoka = FontFamily(Font(R.font.fredoka_500, FontWeight.Medium), Font(R.font.fredoka_600, FontWeight.SemiBold), Font(R.font.fredoka_700, FontWeight.Bold),
    Font(R.font.fredoka_700, FontWeight.ExtraBold))
val Nunito = FontFamily(Font(R.font.nunito_500, FontWeight.Normal), Font(R.font.nunito_500, FontWeight.Medium), Font(R.font.nunito_700, FontWeight.SemiBold),
    Font(R.font.nunito_700, FontWeight.Bold), Font(R.font.nunito_800, FontWeight.ExtraBold), Font(R.font.nunito_900, FontWeight.Black))

private fun typography() = Typography(
    displaySmall = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 38.sp, lineHeight = 44.sp, color = Kid.ink),
    headlineLarge = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 40.sp, color = Kid.ink),
    headlineMedium = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 36.sp, color = Kid.ink),
    headlineSmall = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, lineHeight = 31.sp, color = Kid.ink),
    titleLarge = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, color = Kid.ink),
    titleMedium = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, lineHeight = 26.sp, color = Kid.ink),
    bodyLarge = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp, color = Kid.ink),
    bodyMedium = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 26.sp, color = Kid.ink),
    bodySmall = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, color = Kid.ink),
    labelLarge = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Kid.ink),
    labelMedium = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Kid.ink),
)

@Composable
fun KidTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val reduce = androidx.compose.runtime.remember(ctx) {
        runCatching {
            android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val scheme = if (Kid.dark) darkColorScheme(primary = Kid.primary, secondary = Kid.orange, tertiary = Kid.green, background = Kid.bg, surface = Kid.card,
            onPrimary = Color(0xFF0F1628), onBackground = Kid.ink, onSurface = Kid.ink, outline = Kid.line)
        else lightColorScheme(primary = Kid.primary, secondary = Kid.orange, tertiary = Kid.green, background = Kid.bg, surface = Kid.card,
            onPrimary = Color.White, onBackground = Kid.ink, onSurface = Kid.ink, outline = Kid.line)
    MaterialTheme(colorScheme = scheme, typography = typography()) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalTextStyle provides TextStyle(fontFamily = Nunito, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Kid.ink),
            LocalReduceMotion provides reduce,
            content = content)
    }
}
