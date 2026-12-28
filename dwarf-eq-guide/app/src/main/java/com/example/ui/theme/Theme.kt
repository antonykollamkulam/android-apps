package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = StarCyan,
    onPrimary = DeepSpaceBlue,
    primaryContainer = StarCyanContainer,
    onPrimaryContainer = StarCyan,
    secondary = NebulaPurple,
    onSecondary = Color.White,
    secondaryContainer = NebulaPurpleContainer,
    onSecondaryContainer = StarWhite,
    background = DeepSpaceBlue,
    onBackground = StarWhite,
    surface = MidnightBlue,
    onSurface = StarWhite,
    surfaceVariant = SlateBlue,
    onSurfaceVariant = StarWhiteMuted,
    error = ErrorRed,
    onError = Color.White
)

private val NightVisionColorScheme = darkColorScheme(
    primary = NightRedPrimary,
    onPrimary = NightBlack,
    primaryContainer = NightRedContainer,
    onPrimaryContainer = NightRedText,
    secondary = NightRedText,
    onSecondary = NightBlack,
    secondaryContainer = NightSurfaceVariant,
    onSecondaryContainer = NightRedText,
    background = NightBlack,
    onBackground = NightRedText,
    surface = NightSurface,
    onSurface = NightRedText,
    surfaceVariant = NightSurfaceVariant,
    onSurfaceVariant = NightRedMuted,
    error = NightRedPrimary,
    onError = NightBlack
)

@Composable
fun MyApplicationTheme(
    nightVision: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (nightVision) NightVisionColorScheme else DarkColorScheme,
        typography = Typography,
        content = content
    )
}
