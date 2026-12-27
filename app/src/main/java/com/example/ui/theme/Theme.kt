package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SolarisDarkColorScheme = darkColorScheme(
    primary = SolarGold,
    onPrimary = DeepSpaceObsidian,
    primaryContainer = DuskPlum,
    onPrimaryContainer = SolarCoreLight,
    secondary = DuskCoral,
    onSecondary = DeepSpaceObsidian,
    secondaryContainer = DeepSpaceSurfaceHigh,
    onSecondaryContainer = GlassWhite,
    tertiary = SolarAmber,
    onTertiary = DeepSpaceObsidian,
    background = DeepSpaceObsidian,
    onBackground = GlassWhite,
    surface = DeepSpaceSurface,
    onSurface = GlassWhite,
    surfaceVariant = DeepSpaceSurfaceHigh,
    onSurfaceVariant = GlassMuted,
    outline = GlassBorder,
    surfaceContainerLowest = DeepSpaceObsidian,
    surfaceContainerLow = DeepSpaceSurface,
    surfaceContainer = DeepSpaceSurface,
    surfaceContainerHigh = DeepSpaceSurfaceHigh,
    surfaceContainerHighest = DeepSpaceSurfaceHigh,
)

@Composable
fun SolarisWallpaperTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SolarisDarkColorScheme,
        typography = AppTypography,
        content = content,
    )
}
