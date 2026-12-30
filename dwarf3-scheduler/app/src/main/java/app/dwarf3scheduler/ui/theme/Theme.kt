package app.dwarf3scheduler.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val DeepSpaceBlue = Color(0xFF040B16)
val MidnightBlue = Color(0xFF0A192F)
val ElevatedNavy = Color(0xFF112240)
val BorderNavy = Color(0xFF1E3A5F)
val StarCyan = Color(0xFF64FFDA)
val NebulaPurple = Color(0xFFB388FF)
val StarWhite = Color(0xFFE6F1FF)
val StarWhiteMuted = Color(0xFF8892B0)
val WarningAmber = Color(0xFFFFB74D)
val ErrorRed = Color(0xFFFF5252)
val SuccessGreen = Color(0xFF4CAF50)

private val DarkColors = darkColorScheme(
    primary = StarCyan,
    onPrimary = DeepSpaceBlue,
    secondary = NebulaPurple,
    onSecondary = DeepSpaceBlue,
    background = DeepSpaceBlue,
    onBackground = StarWhite,
    surface = MidnightBlue,
    onSurface = StarWhite,
    surfaceVariant = ElevatedNavy,
    onSurfaceVariant = StarWhiteMuted,
    outline = BorderNavy,
    error = ErrorRed,
    onError = DeepSpaceBlue
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        color = StarWhite
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        color = StarWhite
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = StarWhite
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = StarWhiteMuted
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    )
)

@Composable
fun Dwarf3SchedulerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = AppTypography,
        content = content
    )
}
