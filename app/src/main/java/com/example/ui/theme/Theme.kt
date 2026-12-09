package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val UtvCinematicColorScheme = darkColorScheme(
    primary = IceBlue,
    onPrimary = MidnightBlack,
    primaryContainer = IceBlueTint,
    onPrimaryContainer = TextPrimary,
    secondary = CinemaCoral,
    onSecondary = TextPrimary,
    secondaryContainer = CinemaCrimsonTint,
    onSecondaryContainer = TextPrimary,
    tertiary = CinemaGold,
    onTertiary = MidnightBlack,
    tertiaryContainer = CinemaAmberTint,
    onTertiaryContainer = TextPrimary,
    background = MidnightBlack,
    onBackground = TextPrimary,
    surface = DarkGraphite,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = MidnightBlack,
    surfaceContainerLow = DeepBlack,
    surfaceContainer = DarkGraphite,
    surfaceContainerHigh = ElevatedSurface,
    surfaceContainerHighest = SelectedSurface,
    outline = SubtleDivider,
    outlineVariant = SubtleRim,
    error = StatusError,
    onError = MidnightBlack,
)

val UsmanTvShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp),
)

@Composable
fun UsmanTvTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = UtvCinematicColorScheme,
        typography = UsmanTvTypography,
        shapes = UsmanTvShapes,
        content = content,
    )
}
