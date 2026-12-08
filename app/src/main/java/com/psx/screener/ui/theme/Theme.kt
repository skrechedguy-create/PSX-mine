package com.psx.screener.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PsxDarkColorScheme = darkColorScheme(
    primary = BullishEmerald,
    onPrimary = ObsidianBackground,
    primaryContainer = BullishEmeraldContainer,
    onPrimaryContainer = BullishEmerald,
    secondary = SignalCyan,
    onSecondary = ObsidianBackground,
    secondaryContainer = SignalCyanContainer,
    onSecondaryContainer = SignalCyan,
    tertiary = ShariahGold,
    onTertiary = ObsidianBackground,
    tertiaryContainer = ShariahGoldContainer,
    onTertiaryContainer = ShariahGold,
    error = BearishCrimson,
    onError = ObsidianBackground,
    errorContainer = BearishCrimsonContainer,
    onErrorContainer = BearishCrimson,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = TerminalSurface,
    onSurface = TextPrimary,
    surfaceVariant = TerminalSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = TerminalBorder,
    outlineVariant = TerminalBorder,
)

private val PsxShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun PsxScreenerTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = PsxDarkColorScheme,
        typography = PsxTypography,
        shapes = PsxShapes,
        content = content,
    )
}
