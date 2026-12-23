package com.openloy.led.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val LedBg = Color(0xFF0A0A0C)
val LedSurface = Color(0xFF131317)
val LedSurfaceElevated = Color(0xFF1C1C22)
val LedCyan = Color(0xFF3B82F6)       // Primary crisp cobalt accent
val LedPurple = Color(0xFFA1A1AA)     // Neutral zinc secondary
val LedAmber = Color(0xFFF59E0B)      // Restrained amber highlight
val LedGreen = Color(0xFF22C55E)      // Hardware connected status
val LedPink = Color(0xFFEF4444)       // Clean stop / destructive red
val LedMuted = Color(0xFF8E8E98)

private val LedDarkColors = darkColorScheme(
    primary = Color(0xFFF4F4F5),
    onPrimary = Color(0xFF09090B),
    primaryContainer = Color(0xFF1E293B),
    onPrimaryContainer = Color(0xFFE2E8F0),
    secondary = Color(0xFF3B82F6),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = LedGreen,
    onTertiary = Color(0xFF052E16),
    background = LedBg,
    onBackground = Color(0xFFF4F4F5),
    surface = LedSurface,
    onSurface = Color(0xFFF4F4F5),
    surfaceVariant = LedSurfaceElevated,
    onSurfaceVariant = LedMuted,
    outline = Color(0xFF27272F)
)

@Composable
fun OpenLoyLedTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LedDarkColors,
        content = content
    )
}
