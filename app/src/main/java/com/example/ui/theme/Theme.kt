package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val GeissDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = CyanMuted,
    onPrimaryContainer = ElectricCyan,
    secondary = PlasmaMagenta,
    onSecondary = TextPrimary,
    secondaryContainer = MagentaMuted,
    onSecondaryContainer = PlasmaMagenta,
    tertiary = AcidLime,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = CarbonSurface,
    onSurface = TextPrimary,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = CarbonContainer,
    outline = GlassBorder,
    error = ErrorCoral,
    onError = ObsidianVoid
)

private val GeissShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun GeissDropTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = GeissDarkColorScheme,
        typography = GeissTypography,
        shapes = GeissShapes,
        content = content
    )
}
