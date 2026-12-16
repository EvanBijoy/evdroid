package com.opendroid.ai.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.sin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.opendroid.ai.R
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle
import kotlinx.coroutines.delay

enum class CapriSpriteState {
    IDLE,
    THINKING,
    SPEAKING,
    ALERT,
    PEEK,
    NAP
}

private val POKE_LINES = listOf(
    "Watch the hair, runner!",
    "NPU's purring — give me a real target.",
    "Careful, we're wired straight into your Accessibility tree.",
    "All systems jacked in. Hit me with a command!"
)

/**
 * Animated Capri character rig using extracted `capri-desktop` sprite sheets & artwork.
 * Supports IDLE sway, THINKING/SPEAKING energy bloom, PEEK/NAP edge tuck, ALERT flash,
 * and interactive tap reactions with the `click.png` spark ring.
 */
@Composable
fun CapriCharacterRig(
    state: CapriSpriteState,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    onPoke: ((String) -> Unit)? = null
) {
    val colors = AppTheme.colors
    val infinite = rememberInfiniteTransition(label = "capri_rig")

    val sway by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    CapriSpriteState.THINKING, CapriSpriteState.SPEAKING -> 460
                    CapriSpriteState.ALERT -> 240
                    CapriSpriteState.NAP -> 2600
                    else -> 1850
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sway"
    )

    val pulse by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(720, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    var pokeCount by remember { mutableIntStateOf(0) }
    var sparkFrame by remember { mutableIntStateOf(-1) }

    LaunchedEffect(pokeCount) {
        if (pokeCount > 0) {
            for (f in 0 until 12) {
                sparkFrame = f
                delay(28)
            }
            sparkFrame = -1
        }
    }

    val pokeScale by animateFloatAsState(
        targetValue = if (sparkFrame >= 0) 1.12f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pokeScale"
    )

    val tuckOffsetY = when (state) {
        CapriSpriteState.PEEK -> 18.dp
        CapriSpriteState.NAP -> 26.dp
        else -> 0.dp
    }
    val rigAlpha = if (state == CapriSpriteState.NAP) 0.72f else 1f
    val floatY = when (state) {
        CapriSpriteState.THINKING, CapriSpriteState.SPEAKING -> sway * 3.5f
        CapriSpriteState.ALERT -> sway * 2.5f
        CapriSpriteState.NAP -> sway * 1.0f
        else -> sway * 2.2f
    }
    val rotDeg = when (state) {
        CapriSpriteState.THINKING, CapriSpriteState.SPEAKING -> sway * 3.2f
        CapriSpriteState.ALERT -> sway * 4.5f
        else -> sway * 1.6f
    }

    val clickSheet = ImageBitmap.imageResource(id = R.drawable.capri_sprite_click)
    val glowColor = when (state) {
        CapriSpriteState.ALERT -> colors.accentCrimson
        CapriSpriteState.THINKING -> colors.accentCyan
        CapriSpriteState.SPEAKING -> colors.accentMaskGreen
        else -> colors.accentCrimson
    }

    Box(
        modifier = modifier
            .size(size)
            .offset(y = tuckOffsetY)
            .alpha(rigAlpha)
            .graphicsLayer {
                translationY = floatY
                rotationZ = rotDeg
                scaleX = pokeScale
                scaleY = pokeScale
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                pokeCount++
                val line = POKE_LINES[(pokeCount - 1) % POKE_LINES.size]
                onPoke?.invoke(line)
            },
        contentAlignment = Alignment.Center
    ) {
        // Mainframe crimson / cyan energy bloom behind sprite
        if (state == CapriSpriteState.THINKING || state == CapriSpriteState.SPEAKING || state == CapriSpriteState.ALERT) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = pulse * 0.42f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        Image(
            painter = painterResource(id = R.drawable.capri_perch),
            contentDescription = "Capri character sprite",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        // Signature capri-desktop click spark burst overlay
        if (sparkFrame in 0 until 20) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val frameW = clickSheet.width / 20
                val frameH = clickSheet.height
                drawImage(
                    image = clickSheet,
                    srcOffset = IntOffset(sparkFrame * frameW, 0),
                    srcSize = IntSize(frameW, frameH),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt())
                )
            }
        }
    }
}

/**
 * Compact Mainframe Holocall / Call-Sigil visual card using `capri-desktop` holocall portraits.
 */
@Composable
fun CapriHolocallBanner(
    state: CapriSpriteState,
    statusText: String,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val resId = when (state) {
        CapriSpriteState.SPEAKING -> R.drawable.capri_holocall_speaking
        CapriSpriteState.THINKING -> R.drawable.capri_holocall_thinking
        CapriSpriteState.ALERT -> R.drawable.capri_holocall_angry
        else -> R.drawable.capri_holocall_idle
    }
    val shape = CutCornerShape(topEnd = 10.dp, bottomStart = 10.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = colors.glassPanel,
        border = BorderStroke(1.dp, colors.glassRim)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 7.2f)
                .clip(shape)
        ) {
            Image(
                painter = painterResource(id = resId),
                contentDescription = "Capri Holocall",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                colors.background.copy(alpha = 0.85f)
                            )
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusText,
                    style = MonoTelemetryStyle,
                    color = colors.textPrimary
                )
                TelemetryBadge(
                    text = when (state) {
                        CapriSpriteState.SPEAKING -> "HOLOCALL // LIVE"
                        CapriSpriteState.THINKING -> "NPU // SYNC"
                        CapriSpriteState.ALERT -> "GUARDRAIL"
                        else -> "RELIC // LINKED"
                    },
                    tone = when (state) {
                        CapriSpriteState.ALERT -> BadgeTone.GUARDRAIL
                        CapriSpriteState.SPEAKING, CapriSpriteState.THINKING -> BadgeTone.ACTIVE
                        else -> BadgeTone.NEUTRAL
                    }
                )
            }
        }
    }
}

/**
 * Cyberpunk pixel-block & scanline dissolve transition for HUD open/close.
 */
@Composable
fun CapriPixelBlockTransition(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = AppTheme.colors
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "pixel_block_progress"
    )

    Box(modifier = modifier) {
        Box(
            modifier = Modifier.graphicsLayer {
                alpha = progress.coerceIn(0f, 1f)
                scaleY = 0.92f + 0.08f * progress
                translationX = if (progress > 0.02f && progress < 0.95f) {
                    sin(progress * 48f) * (1f - progress) * 16f
                } else {
                    0f
                }
            }
        ) {
            content()
        }

        if (progress > 0.01f && progress < 0.98f) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val cols = 16
                val rows = 8
                val cellW = size.width / cols
                val cellH = size.height / rows
                val palette = listOf(
                    colors.accentCrimson,
                    colors.accentMaskGreen,
                    colors.accentCyan,
                    colors.glassRim
                )

                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val hash = ((c * 37 + r * 17) % 29) / 29f * 0.78f
                        val dist = kotlin.math.abs(progress - hash)
                        if (dist < 0.22f) {
                            val blockAlpha = (1f - dist / 0.22f) * 0.85f
                            val blockColor = palette[(c + r * 3) % palette.size]
                            drawRect(
                                color = blockColor.copy(alpha = blockAlpha),
                                topLeft = Offset(c * cellW, r * cellH),
                                size = Size(cellW + 1f, cellH + 1f)
                            )
                        }
                    }
                }

                // Horizontal cyber scanline slice
                val scanY = (1f - progress) * size.height
                drawRect(
                    color = colors.accentCyan.copy(alpha = 0.55f * (1f - progress)),
                    topLeft = Offset(0f, scanY),
                    size = Size(size.width, 4f)
                )
            }
        }
    }
}
