package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SuenosDarkColorScheme = darkColorScheme(
    primary = PitchEmerald,
    onPrimary = PitchEmeraldDark,
    primaryContainer = PitchEmeraldContainer,
    onPrimaryContainer = PitchEmerald,
    secondary = SkyBroadcast,
    onSecondary = ObsidianBlack,
    secondaryContainer = ObsidianElevated,
    onSecondaryContainer = CrispWhite,
    tertiary = CardAmber,
    onTertiary = CardAmberDark,
    background = ObsidianBlack,
    onBackground = CrispWhite,
    surface = ObsidianSurface,
    onSurface = CrispWhite,
    surfaceVariant = ObsidianContainer,
    onSurfaceVariant = SoftSilver,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianContainer,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = SlateOutline,
    outline = SlateOutline,
    outlineVariant = SlateOutline.copy(alpha = 0.5f),
    error = LiveCrimson,
    onError = CrispWhite,
    errorContainer = LiveCrimsonDark,
    onErrorContainer = CrispWhite,
)

val SuenosShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SuenosTvTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SuenosDarkColorScheme,
        typography = SuenosTypography,
        shapes = SuenosShapes,
        content = content,
    )
}
