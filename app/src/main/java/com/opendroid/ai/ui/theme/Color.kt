package com.opendroid.ai.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * CAPRI // RELIC HUD palette.
 * Pitch-black void (#08090C), carbon surface (#111217), 1dp tactical borders (#262932),
 * crimson-magenta (#FF1744 / #FF0055) alert/active shards, and neon mask-green (#10E84B) visor telemetry.
 */
data class OpenDroidColors(
    val background: Color,
    val surface: Color,
    val cardBackground: Color,
    val borderColor: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentCrimson: Color,
    val accentMagenta: Color,
    val accentMaskGreen: Color,
    val accentCobalt: Color,
    val accentAmber: Color,
    val accentSuccess: Color,
    val accentNeonGreen: Color,
    val accentGreenButton: Color,
    val accentPurple: Color,
    val accentCyan: Color,
    val accentRed: Color,
    val accentOrange: Color,
    val isDark: Boolean
)

val DarkPalette = OpenDroidColors(
    background = Color(0xFF08090C),      // Relic Void
    surface = Color(0xFF111217),         // Carbon Panel
    cardBackground = Color(0xFF181A22),  // Elevated Carbon
    borderColor = Color(0xFF262932),     // 1dp Relic Hairline
    textPrimary = Color(0xFFF5F5F7),     // Crisp Off-White
    textSecondary = Color(0xFF9CA3AF),   // Cool Slate
    accentCrimson = Color(0xFFFF1744),   // Capri Hair Crimson
    accentMagenta = Color(0xFFFF0055),   // Capri Magenta Edge
    accentMaskGreen = Color(0xFF10E84B), // Capri Visor Green
    accentCobalt = Color(0xFF10E84B),    // Primary active NPU state -> Mask Green
    accentAmber = Color(0xFFFF1744),     // Guardrail / Alert -> Crimson
    accentSuccess = Color(0xFF10E84B),   // Completed -> Mask Green
    accentNeonGreen = Color(0xFF10E84B),
    accentGreenButton = Color(0xFF10E84B),
    accentPurple = Color(0xFFFF0055),
    accentCyan = Color(0xFF10E84B),
    accentRed = Color(0xFFFF1744),
    accentOrange = Color(0xFFFF1744),
    isDark = true
)

val LightPalette = OpenDroidColors(
    background = Color(0xFFF5F5F7),      // Crisp Off-White Editorial
    surface = Color(0xFFFFFFFF),         // Pure White Panel
    cardBackground = Color(0xFFECEEF2),  // Light Carbon
    borderColor = Color(0xFFD4D7E0),     // 1dp Hairline
    textPrimary = Color(0xFF08090C),     // Void Ink
    textSecondary = Color(0xFF4B5563),   // Slate 600
    accentCrimson = Color(0xFFE11D48),
    accentMagenta = Color(0xFFDB2777),
    accentMaskGreen = Color(0xFF059669),
    accentCobalt = Color(0xFF059669),
    accentAmber = Color(0xFFE11D48),
    accentSuccess = Color(0xFF059669),
    accentNeonGreen = Color(0xFF059669),
    accentGreenButton = Color(0xFF059669),
    accentPurple = Color(0xFFDB2777),
    accentCyan = Color(0xFF059669),
    accentRed = Color(0xFFE11D48),
    accentOrange = Color(0xFFE11D48),
    isDark = false
)

val LocalOpenDroidColors = compositionLocalOf { DarkPalette }

object AppTheme {
    val colors: OpenDroidColors
        @Composable
        @ReadOnlyComposable
        get() = LocalOpenDroidColors.current
}

val DarkBackground: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.background

val DarkSurface: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.surface

val CardBackground: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.cardBackground

val BorderColor: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.borderColor

val TextPrimary: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.textPrimary

val TextSecondary: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.textSecondary

val AccentNeonGreen: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.accentMaskGreen

val AccentGreenButton: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.accentMaskGreen

val AccentPurple: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.accentMagenta

val AccentCyan: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.accentMaskGreen

val AccentRed: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.accentCrimson

val AccentOrange: Color
    @Composable
    @ReadOnlyComposable
    get() = AppTheme.colors.accentCrimson
