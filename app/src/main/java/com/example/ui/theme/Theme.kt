package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorElevatedSurface = androidx.compose.ui.graphics.Color(0xFF283142)

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioAmber,
    onPrimary = StudioObsidian,
    primaryContainer = StudioAmberDim,
    onPrimaryContainer = StudioAmberBright,
    secondary = StudioCyan,
    onSecondary = StudioObsidian,
    secondaryContainer = StudioCyanDim,
    onSecondaryContainer = StudioCyan,
    tertiary = StudioViolet,
    onTertiary = StudioObsidian,
    tertiaryContainer = StudioVioletDim,
    onTertiaryContainer = StudioViolet,
    background = StudioObsidian,
    onBackground = StudioTextPrimary,
    surface = StudioDeck,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioStrip,
    onSurfaceVariant = StudioTextSecondary,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioDeck,
    surfaceContainer = StudioStrip,
    surfaceContainerHigh = StudioStripElevated,
    surfaceContainerHighest = ColorElevatedSurface,
    outline = StudioBorder,
    outlineVariant = StudioBorderSubtle,
    error = StudioCrimson,
    onError = StudioTextPrimary,
    errorContainer = StudioCrimsonDim,
    onErrorContainer = StudioCrimson,
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun MidiCraftTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
