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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opendroid.ai.R
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle
import com.opendroid.ai.ui.theme.ShareTechMonoFontFamily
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
    "Watch the hair!",
    "NPU's purring. Give me a real target.",
    "Careful, we're wired straight into your screen.",
    "All systems hot. What's the play?"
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

private data class CyberShard(
    val xFrac: Float,
    val yFrac: Float,
    val wFrac: Float,
    val hFrac: Float,
    val triggerAt: Float,
    val colorSlot: Int,
    val isSlice: Boolean
)

/**
 * Stylized Cyberpunk micro-shard & laser-scanline dissolve transition for HUD open/close.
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
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "pixel_block_progress"
    )

    val shards = remember(visible) {
        val rng = Random(System.nanoTime())
        List(44) { idx ->
            val isSlice = idx % 5 == 0
            CyberShard(
                xFrac = rng.nextFloat() * 0.92f,
                yFrac = rng.nextFloat() * 0.94f,
                wFrac = if (isSlice) 0.08f + rng.nextFloat() * 0.18f else 0.012f + rng.nextFloat() * 0.032f,
                hFrac = if (isSlice) 0.008f + rng.nextFloat() * 0.014f else 0.016f + rng.nextFloat() * 0.038f,
                triggerAt = 0.08f + rng.nextFloat() * 0.72f,
                colorSlot = rng.nextInt(4),
                isSlice = isSlice
            )
        }
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier.graphicsLayer {
                alpha = progress.coerceIn(0f, 1f)
                val s = 0.95f + 0.05f * progress
                scaleX = s
                scaleY = s
                translationX = if (progress > 0.03f && progress < 0.94f) {
                    sin(progress * 36f) * (1f - progress) * 7f
                } else {
                    0f
                }
            }
        ) {
            content()
        }

        if (progress > 0.01f && progress < 0.98f) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val palette = listOf(
                    colors.accentCyan,
                    colors.accentCrimson,
                    colors.accentMaskGreen,
                    colors.textPrimary
                )

                // Scattered organic micro-shards and thin horizontal data slices
                for (shard in shards) {
                    val dist = abs(progress - shard.triggerAt)
                    val window = if (shard.isSlice) 0.18f else 0.24f
                    if (dist < window) {
                        val life = 1f - (dist / window)
                        val alpha = life * (if (shard.isSlice) 0.48f else 0.65f)
                        drawRect(
                            color = palette[shard.colorSlot].copy(alpha = alpha),
                            topLeft = Offset(shard.xFrac * size.width, shard.yFrac * size.height),
                            size = Size(shard.wFrac * size.width, shard.hFrac * size.height)
                        )
                    }
                }

                // Dual thin laser scanline sweep (cyan + crimson)
                val scanY = (1f - progress) * size.height
                val scanAlpha = (1f - progress) * 0.65f
                drawRect(
                    color = colors.accentCyan.copy(alpha = scanAlpha),
                    topLeft = Offset(0f, scanY),
                    size = Size(size.width, 3f)
                )
                drawRect(
                    color = colors.accentCrimson.copy(alpha = scanAlpha * 0.6f),
                    topLeft = Offset(0f, (scanY + 6f).coerceAtMost(size.height)),
                    size = Size(size.width, 1.5f)
                )
            }
        }
    }
}

enum class CapriEventStyle {
    NONE,
    FOCUS,
    CHARGING,
    BATTERY_LOW,
    THERMAL
}

/**
 * Distinct, subtle ambient animation layer rendered over the HUD card border
 * for Focus Nudge, Charging Surge, Low Battery Flicker, and Thermal Heat-Wave.
 */
@Composable
fun CapriEventAuraOverlay(
    style: CapriEventStyle,
    modifier: Modifier = Modifier
) {
    if (style == CapriEventStyle.NONE) return
    val colors = AppTheme.colors
    val infinite = rememberInfiniteTransition(label = "capri_event_aura")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (style) {
                    CapriEventStyle.CHARGING -> 1100
                    CapriEventStyle.BATTERY_LOW -> 850
                    CapriEventStyle.THERMAL -> 1400
                    CapriEventStyle.FOCUS -> 2200
                    CapriEventStyle.NONE -> 1000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "aura_phase"
    )

    Canvas(modifier = modifier) {
        when (style) {
            CapriEventStyle.FOCUS -> {
                // Calm expanding cyan/violet sonar breath ring
                val radius = size.minDimension * (0.28f + 0.48f * phase)
                drawCircle(
                    color = colors.accentCyan.copy(alpha = (1f - phase) * 0.30f),
                    radius = radius,
                    center = Offset(size.width * 0.5f, size.height * 0.5f)
                )
            }
            CapriEventStyle.CHARGING -> {
                // Neon-green & cyan horizontal voltage surge sweep
                val sweepX = phase * (size.width * 1.3f) - size.width * 0.15f
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            colors.accentMaskGreen.copy(alpha = 0.28f),
                            colors.accentCyan.copy(alpha = 0.36f),
                            Color.Transparent
                        ),
                        startX = sweepX - 90f,
                        endX = sweepX + 90f
                    ),
                    size = size
                )
            }
            CapriEventStyle.BATTERY_LOW -> {
                // Pulsing crimson low-juice segmented bar along bottom edge
                val segCount = 10
                val segW = size.width / segCount
                val pulseAlpha = if (phase < 0.5f) 0.7f else 0.22f
                for (i in 0 until 2) {
                    drawRect(
                        color = colors.accentCrimson.copy(alpha = pulseAlpha),
                        topLeft = Offset(i * segW + 4f, size.height - 5f),
                        size = Size(segW - 8f, 3.5f)
                    )
                }
            }
            CapriEventStyle.THERMAL -> {
                // Rising amber-to-crimson heat-wave shimmer lines
                for (i in 0..3) {
                    val localPhase = (phase + i * 0.25f) % 1f
                    val y = size.height * (1f - localPhase)
                    val alpha = sin(localPhase * Math.PI.toFloat()) * 0.35f
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                colors.holoGold.copy(alpha = alpha),
                                colors.accentCrimson.copy(alpha = alpha),
                                Color.Transparent
                            )
                        ),
                        topLeft = Offset(0f, y),
                        size = Size(size.width, 3f)
                    )
                }
            }
            CapriEventStyle.NONE -> Unit
        }
    }
}

enum class BubbleTailDirection {
    DOWN_LEFT,
    DOWN_RIGHT,
    UP_RIGHT
}

/**
 * Exact `capri-desktop` CRT speech bubble (`Pasted image (3)`):
 * chamfered octagonal cyan outline, scanline CRT fill, crimson left bar,
 * dim `> sys:` line, `CAPRI:` crimson label, cyan reply text, and pointed tail.
 */
@Composable
fun CapriCrtSpeechBubble(
    sysLine: String,
    message: String,
    tail: BubbleTailDirection = BubbleTailDirection.DOWN_LEFT,
    modifier: Modifier = Modifier
) {
    val cyan = Color(0xFF38D9F5)
    val textCyan = Color(0xFF32B8FF)
    val crimson = Color(0xFFE82246)
    val crtBg = Color(0xF206090D)

    val infinite = rememberInfiniteTransition(label = "crt_cursor")
    val cursorAlpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(480, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursor_blink"
    )

    Box(
        modifier = modifier
            .widthIn(max = 248.dp)
            .padding(
                top = if (tail == BubbleTailDirection.UP_RIGHT) 12.dp else 0.dp,
                bottom = if (tail != BubbleTailDirection.UP_RIGHT) 12.dp else 0.dp
            )
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val cut = 8.dp.toPx()
            val w = size.width
            val h = size.height
            val boxPath = Path().apply {
                moveTo(cut, 0f)
                lineTo(w - cut, 0f)
                lineTo(w, cut)
                lineTo(w, h - cut)
                lineTo(w - cut, h)
                lineTo(cut, h)
                lineTo(0f, h - cut)
                lineTo(0f, cut)
                close()
            }
            drawPath(path = boxPath, color = crtBg)

            var y = 3f
            while (y < h - 2f) {
                drawLine(
                    color = cyan.copy(alpha = 0.055f),
                    start = Offset(3f, y),
                    end = Offset(w - 3f, y),
                    strokeWidth = 1f
                )
                y += 4f
            }

            drawPath(
                path = boxPath,
                color = cyan,
                style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round)
            )

            val tailPath = Path()
            val tailOutline = Path()
            when (tail) {
                BubbleTailDirection.DOWN_LEFT -> {
                    val x0 = 26.dp.toPx().coerceAtMost(w * 0.4f)
                    tailPath.apply {
                        moveTo(x0, h - 1f)
                        lineTo(x0 + 18.dp.toPx(), h - 1f)
                        lineTo(x0 + 6.dp.toPx(), h + 11.dp.toPx())
                        close()
                    }
                    tailOutline.apply {
                        moveTo(x0, h)
                        lineTo(x0 + 6.dp.toPx(), h + 11.dp.toPx())
                        lineTo(x0 + 18.dp.toPx(), h)
                    }
                }
                BubbleTailDirection.DOWN_RIGHT -> {
                    val x0 = (w - 44.dp.toPx()).coerceAtLeast(w * 0.5f)
                    tailPath.apply {
                        moveTo(x0, h - 1f)
                        lineTo(x0 + 18.dp.toPx(), h - 1f)
                        lineTo(x0 + 12.dp.toPx(), h + 11.dp.toPx())
                        close()
                    }
                    tailOutline.apply {
                        moveTo(x0, h)
                        lineTo(x0 + 12.dp.toPx(), h + 11.dp.toPx())
                        lineTo(x0 + 18.dp.toPx(), h)
                    }
                }
                BubbleTailDirection.UP_RIGHT -> {
                    val x0 = (w - 48.dp.toPx()).coerceAtLeast(w * 0.5f)
                    tailPath.apply {
                        moveTo(x0, 1f)
                        lineTo(x0 + 18.dp.toPx(), 1f)
                        lineTo(x0 + 12.dp.toPx(), -11.dp.toPx())
                        close()
                    }
                    tailOutline.apply {
                        moveTo(x0, 0f)
                        lineTo(x0 + 12.dp.toPx(), -11.dp.toPx())
                        lineTo(x0 + 18.dp.toPx(), 0f)
                    }
                }
            }
            drawPath(path = tailPath, color = crtBg)
            drawPath(
                path = tailOutline,
                color = cyan,
                style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round)
            )
        }

        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(crimson)
            )
            Spacer(modifier = Modifier.width(9.dp))
            Column {
                Text(
                    text = "> $sysLine",
                    fontFamily = ShareTechMonoFontFamily,
                    fontStyle = FontStyle.Italic,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF848D9A)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = crimson, fontWeight = FontWeight.Bold)) {
                            append("CAPRI: ")
                        }
                        withStyle(SpanStyle(color = textCyan)) {
                            append(message)
                        }
                        if (cursorAlpha > 0.45f) {
                            withStyle(SpanStyle(color = textCyan)) {
                                append(" \u258C")
                            }
                        }
                    },
                    fontFamily = ShareTechMonoFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

/**
 * Plays a horizontal sprite strip from `res/drawable-nodpi/`.
 */
@Composable
fun CapriSpriteStrip(
    resId: Int,
    frameCount: Int,
    frameDelayMs: Long,
    modifier: Modifier = Modifier,
    loop: Boolean = true,
    mirror: Boolean = false
) {
    val sheet = ImageBitmap.imageResource(id = resId)
    var frame by remember(resId, loop) { mutableIntStateOf(0) }

    LaunchedEffect(resId, loop) {
        frame = 0
        if (loop) {
            while (true) {
                delay(frameDelayMs)
                frame = (frame + 1) % frameCount
            }
        } else {
            for (i in 0 until frameCount) {
                frame = i
                delay(frameDelayMs)
            }
        }
    }

    Canvas(
        modifier = modifier.graphicsLayer {
            if (mirror) scaleX = -1f
        }
    ) {
        val frameW = (sheet.width / frameCount).coerceAtLeast(1)
        val frameH = sheet.height
        drawImage(
            image = sheet,
            srcOffset = IntOffset(frame * frameW, 0),
            srcSize = IntSize(frameW, frameH),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.toInt(), size.height.toInt())
        )
    }
}

/**
 * Swirling & twisting ribbon arrival (`capri_sprite_form`, 9 frames) that plays
 * once whenever a HUD or alert materializes.
 */
@Composable
fun CapriSwirlRibbons(
    triggerKey: Any,
    modifier: Modifier = Modifier,
    mirror: Boolean = false
) {
    var active by remember(triggerKey) { mutableStateOf(true) }
    LaunchedEffect(triggerKey) {
        active = true
        delay(540)
        active = false
    }
    if (active) {
        CapriSpriteStrip(
            resId = R.drawable.capri_sprite_form,
            frameCount = 9,
            frameDelayMs = 55L,
            loop = false,
            mirror = mirror,
            modifier = modifier
        )
    }
}

/**
 * Box-free floating edge alert with distinct animated sprite pose,
 * `form.png` swirl-and-twist entrance, and `capri-desktop` CRT speech bubble.
 */
@Composable
fun CapriEdgeAlertView(
    style: CapriEventStyle,
    message: String,
    triggerKey: Any,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var arriving by remember(triggerKey) { mutableStateOf(true) }
    LaunchedEffect(triggerKey) {
        arriving = true
        delay(200)
        delay(560)
        arriving = false
    }

    val sysLine = when (style) {
        CapriEventStyle.CHARGING -> "power: plugged in"
        CapriEventStyle.BATTERY_LOW -> "battery: low"
        CapriEventStyle.THERMAL -> "thermal: warm"
        CapriEventStyle.FOCUS -> "focus: 15m scroll"
        CapriEventStyle.NONE -> "sys: ping"
    }

    val mirror = style == CapriEventStyle.BATTERY_LOW
    val spriteW = if (style == CapriEventStyle.THERMAL) 168.dp else 112.dp
    val spriteH = if (style == CapriEventStyle.THERMAL) 113.dp else 179.dp

    val bubbleTail = when (style) {
        CapriEventStyle.BATTERY_LOW -> BubbleTailDirection.DOWN_RIGHT
        CapriEventStyle.THERMAL -> BubbleTailDirection.UP_RIGHT
        else -> BubbleTailDirection.DOWN_LEFT
    }

    val bubbleAlign = when (style) {
        CapriEventStyle.BATTERY_LOW, CapriEventStyle.THERMAL -> Alignment.End
        else -> Alignment.Start
    }

    Column(
        horizontalAlignment = bubbleAlign,
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
    ) {
        if (style != CapriEventStyle.THERMAL) {
            CapriCrtSpeechBubble(
                sysLine = sysLine,
                message = message,
                tail = bubbleTail
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(spriteW, spriteH)
        ) {
            when {
                arriving && style != CapriEventStyle.THERMAL && style != CapriEventStyle.FOCUS -> {
                    CapriSpriteStrip(
                        resId = R.drawable.capri_sprite_arrive,
                        frameCount = 14,
                        frameDelayMs = 45L,
                        loop = false,
                        mirror = mirror,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                style == CapriEventStyle.CHARGING -> {
                    CapriSpriteStrip(
                        resId = R.drawable.capri_sprite_dance,
                        frameCount = 16,
                        frameDelayMs = 68L,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                style == CapriEventStyle.BATTERY_LOW -> {
                    CapriSpriteStrip(
                        resId = R.drawable.capri_sprite_glitch,
                        frameCount = 10,
                        frameDelayMs = 85L,
                        mirror = true,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                style == CapriEventStyle.THERMAL -> {
                    CapriSpriteStrip(
                        resId = R.drawable.capri_sprite_laydown,
                        frameCount = 60,
                        frameDelayMs = 36L,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    CapriSpriteStrip(
                        resId = R.drawable.capri_sprite_perch_glitch,
                        frameCount = 10,
                        frameDelayMs = 85L,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            CapriSwirlRibbons(
                triggerKey = triggerKey,
                mirror = mirror,
                modifier = Modifier.size(164.dp, 148.dp)
            )
        }

        if (style == CapriEventStyle.THERMAL) {
            CapriCrtSpeechBubble(
                sysLine = sysLine,
                message = message,
                tail = bubbleTail
            )
        }
    }
}
