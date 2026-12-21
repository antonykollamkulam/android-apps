package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = StarCyan,
    onPrimary = DeepSpaceBlue,
    secondary = NebulaPurple,
    onSecondary = Color.White,
    background = DeepSpaceBlue,
    onBackground = StarWhite,
    surface = MidnightBlue,
    onSurface = StarWhite,
    surfaceVariant = Color(0xFF112240),
    onSurfaceVariant = StarWhiteMuted,
    error = ErrorRed
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
