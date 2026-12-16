package com.opendroid.ai.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle

enum class BadgeTone {
    NEUTRAL,
    ACTIVE,
    GUARDRAIL,
    SUCCESS
}

@Composable
fun HairlineCard(
    modifier: Modifier = Modifier,
    cornerCut: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AppTheme.colors
    val shape = CutCornerShape(topEnd = cornerCut, bottomStart = cornerCut)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = if (colors.isDark) Color(0xEE190B10) else colors.surface,
        border = BorderStroke(1.dp, colors.borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(AppTheme.colors.borderColor)
    )
}

@Composable
fun TelemetryBadge(
    text: String,
    tone: BadgeTone = BadgeTone.NEUTRAL,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val (fg, bg, border) = when (tone) {
        BadgeTone.ACTIVE -> Triple(
            colors.accentCyan,
            colors.accentCyan.copy(alpha = 0.14f),
            colors.accentCyan.copy(alpha = 0.55f)
        )
        BadgeTone.GUARDRAIL -> Triple(
            colors.accentCrimson,
            colors.accentCrimson.copy(alpha = 0.16f),
            colors.glassRim
        )
        BadgeTone.SUCCESS -> Triple(
            colors.accentMaskGreen,
            colors.accentMaskGreen.copy(alpha = 0.14f),
            colors.accentMaskGreen.copy(alpha = 0.50f)
        )
        BadgeTone.NEUTRAL -> Triple(
            colors.textSecondary,
            colors.cardBackground.copy(alpha = 0.45f),
            colors.borderColor
        )
    }

    val shape = CutCornerShape(topEnd = 5.dp, bottomStart = 5.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MonoTelemetryStyle,
            color = fg,
            maxLines = 1
        )
    }
}
