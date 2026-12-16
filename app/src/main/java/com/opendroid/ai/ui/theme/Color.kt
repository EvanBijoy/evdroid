package com.opendroid.ai.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * CAPRI // MAINFRAME GLASS palette (ported from lachydotmcg/capri-desktop).
 * Night City deep void (#160A0E / #0B070A), crimson-tinted translucent glass (#341E24 / #180A10),
 * crimson glass rims (#E84246), hair crimson (#FF0046), neon mask-green (#00E86E),
 * holo cyan (#5EF0F6), and warm coral-ink (#FF8A84 / #F2ECEE).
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
    val glassPanel: Color,
    val glassRim: Color,
    val glassInk: Color,
    val holoGold: Color,
    val isDark: Boolean
)

val DarkPalette = OpenDroidColors(
    background = Color(0xFF0E070A),      // Deep Night City Void
    surface = Color(0xFF1A0D12),         // Crimson Glass Panel
    cardBackground = Color(0xCC241118),  // Translucent Crimson-Obsidian Card
    borderColor = Color(0x99E84246),     // CardRim: 60% #E84246 Crimson Glass Rim
    textPrimary = Color(0xFFF2ECEE),     // Mainframe White
    textSecondary = Color(0xFFFF8A84),   // Mainframe Ink (Coral-Crimson)
    accentCrimson = Color(0xFFFF0046),   // Capri Hair Crimson
    accentMagenta = Color(0xFFE84246),   // ButtonRim Crimson
    accentMaskGreen = Color(0xFF00E86E), // Capri Visor / Accent Green
    accentCobalt = Color(0xFF5EF0F6),    // Night City Holo Cyan
    accentAmber = Color(0xFFF4D646),     // Mainframe Gold
    accentSuccess = Color(0xFF00E86E),   // Completed -> Mask Green
    accentNeonGreen = Color(0xFF00E86E),
    accentGreenButton = Color(0xFF00E86E),
    accentPurple = Color(0xFF7854F0),    // ArtColors Edges Violet
    accentCyan = Color(0xFF5EF0F6),      // Night City Holo Cyan
    accentRed = Color(0xFFFF5F58),       // Mainframe Red
    accentOrange = Color(0xFFF58078),    // Mainframe Salmon
    glassPanel = Color(0xC7341E24),      // Exact MainframeGlassUi.Panel
    glassRim = Color(0xD9E84246),        // Exact MainframeGlassUi.ButtonRim
    glassInk = Color(0xFFFF8A84),        // Exact MainframeGlassUi.Ink
    holoGold = Color(0xFFF4D646),        // Exact MainframeGlassUi.Gold
    isDark = true
)

val LightPalette = OpenDroidColors(
    background = Color(0xFFF6F2F4),      // Warm Editorial Off-White
    surface = Color(0xFFFFFFFF),
    cardBackground = Color(0xFFFAF5F7),
    borderColor = Color(0x88E84246),
    textPrimary = Color(0xFF160A0E),
    textSecondary = Color(0xFF8A4448),
    accentCrimson = Color(0xFFE11D48),
    accentMagenta = Color(0xFFDB2777),
    accentMaskGreen = Color(0xFF059669),
    accentCobalt = Color(0xFF0284C7),
    accentAmber = Color(0xFFD97706),
    accentSuccess = Color(0xFF059669),
    accentNeonGreen = Color(0xFF059669),
    accentGreenButton = Color(0xFF059669),
    accentPurple = Color(0xFF7C3AED),
    accentCyan = Color(0xFF0891B2),
    accentRed = Color(0xFFE11D48),
    accentOrange = Color(0xFFEA580C),
    glassPanel = Color(0xFFF3E9ED),
    glassRim = Color(0xBBE84246),
    glassInk = Color(0xFF9F3A40),
    holoGold = Color(0xFFD97706),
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
