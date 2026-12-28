package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorTokensOutlineVariant = HairlineBorder.copy(alpha = 0.6f)

private val RouteAudioDarkColorScheme = darkColorScheme(
    primary = SpeakerAmber,
    onPrimary = ObsidianBackground,
    primaryContainer = SpeakerAmberContainer,
    onPrimaryContainer = SpeakerAmberBright,
    secondary = BluetoothCyan,
    onSecondary = ObsidianBackground,
    secondaryContainer = BluetoothCyanContainer,
    onSecondaryContainer = BluetoothCyanBright,
    tertiary = StatusEmerald,
    onTertiary = ObsidianBackground,
    tertiaryContainer = StatusEmeraldContainer,
    onTertiaryContainer = StatusEmerald,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = GraphiteSurface,
    onSurface = TextPrimary,
    surfaceVariant = GraphiteSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = GraphiteSurface,
    surfaceContainer = GraphiteSurfaceElevated,
    surfaceContainerHigh = GraphiteSurfaceHighest,
    outline = HairlineBorder,
    outlineVariant = ColorTokensOutlineVariant
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RouteAudioTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = RouteAudioDarkColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
