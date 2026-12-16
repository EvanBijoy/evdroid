package com.opendroid.ai.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class CapriSpriteState {
    IDLE,
    THINKING,
    ALERT
}

/**
 * Procedural perching Capri vector sprite rendered in Jetpack Compose Canvas.
 * Designed to perch on the top-right edge of Relic HUD cards with claw hands
 * gripping the border.
 */
@Composable
fun CapriPerchSprite(
    state: CapriSpriteState = CapriSpriteState.IDLE,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp
) {
    val transition = rememberInfiniteTransition(label = "capri-sprite")

    val floatY by transition.animateFloat(
        initialValue = -1.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == CapriSpriteState.THINKING) 650 else 1900,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatY"
    )

    val hairTwitch by transition.animateFloat(
        initialValue = if (state == CapriSpriteState.THINKING) -2.8f else -0.5f,
        targetValue = if (state == CapriSpriteState.THINKING) 2.8f else 0.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == CapriSpriteState.THINKING) 220 else 1800,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hairTwitch"
    )

    val pulseAlpha by transition.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    CapriSpriteState.THINKING -> 420
                    CapriSpriteState.ALERT -> 300
                    CapriSpriteState.IDLE -> 1500
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val blinkScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 3600
                1f at 0
                1f at 3200
                0.15f at 3320
                1f at 3440
                1f at 3600
            }
        ),
        label = "blink"
    )

    val voidBlack = Color(0xFF08090C)
    val crimson = Color(0xFFFF1744)
    val magenta = Color(0xFFFF0055)
    val maskGreen = if (state == CapriSpriteState.ALERT) {
        Color(0xFFFF1744).copy(alpha = pulseAlpha)
    } else {
        Color(0xFF10E84B).copy(alpha = pulseAlpha)
    }
    val toothWhite = Color(0xFFF5F5F7)

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val dy = floatY * (h / 68f)

        withTransform({
            translate(top = dy)
            rotate(degrees = hairTwitch, pivot = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.45f))
        }) {
            // 1. Back magenta hair shards
            val outerHair = Path().apply {
                moveTo(w * 0.50f, h * 0.04f)
                lineTo(w * 0.30f, h * 0.24f)
                lineTo(w * 0.14f, h * 0.14f)
                lineTo(w * 0.22f, h * 0.40f)
                lineTo(w * 0.08f, h * 0.54f)
                lineTo(w * 0.26f, h * 0.60f)
                lineTo(w * 0.32f, h * 0.80f)
                lineTo(w * 0.50f, h * 0.72f)
                lineTo(w * 0.68f, h * 0.80f)
                lineTo(w * 0.74f, h * 0.60f)
                lineTo(w * 0.92f, h * 0.54f)
                lineTo(w * 0.78f, h * 0.40f)
                lineTo(w * 0.86f, h * 0.14f)
                lineTo(w * 0.70f, h * 0.24f)
                close()
            }
            drawPath(outerHair, color = magenta)

            // 2. Inner crimson hair shards
            val innerHair = Path().apply {
                moveTo(w * 0.50f, h * 0.11f)
                lineTo(w * 0.34f, h * 0.30f)
                lineTo(w * 0.24f, h * 0.46f)
                lineTo(w * 0.34f, h * 0.72f)
                lineTo(w * 0.50f, h * 0.66f)
                lineTo(w * 0.66f, h * 0.72f)
                lineTo(w * 0.76f, h * 0.46f)
                lineTo(w * 0.66f, h * 0.30f)
                close()
            }
            drawPath(innerHair, color = crimson)
        }

        withTransform({ translate(top = dy) }) {
            // 3. Mask-green faceplate
            val mask = Path().apply {
                moveTo(w * 0.29f, h * 0.36f)
                lineTo(w * 0.50f, h * 0.29f)
                lineTo(w * 0.71f, h * 0.36f)
                lineTo(w * 0.68f, h * 0.68f)
                lineTo(w * 0.50f, h * 0.76f)
                lineTo(w * 0.32f, h * 0.68f)
                close()
            }
            drawPath(mask, color = maskGreen)

            // 4. Pitch-black visor cutout
            val visor = Path().apply {
                moveTo(w * 0.33f, h * 0.42f)
                lineTo(w * 0.50f, h * 0.37f)
                lineTo(w * 0.67f, h * 0.42f)
                lineTo(w * 0.64f, h * 0.56f)
                lineTo(w * 0.50f, h * 0.61f)
                lineTo(w * 0.36f, h * 0.56f)
                close()
            }
            drawPath(visor, color = voidBlack)

            // 5. Asymmetric blinking eyes
            val eyeH = (if (state == CapriSpriteState.ALERT) 0.045f else 0.075f) * blinkScale
            val leftEye = Path().apply {
                moveTo(w * 0.38f, h * 0.47f)
                lineTo(w * 0.47f, h * 0.44f)
                lineTo(w * 0.46f, h * (0.44f + eyeH))
                lineTo(w * 0.38f, h * (0.47f + eyeH))
                close()
            }
            drawPath(leftEye, color = if (state == CapriSpriteState.ALERT) crimson else Color(0xFF10E84B))

            val rightEye = Path().apply {
                moveTo(w * 0.53f, h * 0.45f)
                lineTo(w * 0.62f, h * 0.47f)
                lineTo(w * 0.61f, h * (0.47f + eyeH * 0.85f))
                lineTo(w * 0.53f, h * (0.45f + eyeH * 0.85f))
                close()
            }
            drawPath(rightEye, color = crimson)

            // 6. Mischievous toothy grin
            val grin = Path().apply {
                moveTo(w * 0.39f, h * 0.64f)
                lineTo(w * 0.52f, h * 0.67f)
                lineTo(w * 0.62f, h * 0.62f)
                lineTo(w * 0.59f, h * 0.68f)
                lineTo(w * 0.50f, h * 0.72f)
                lineTo(w * 0.41f, h * 0.68f)
                close()
            }
            drawPath(grin, color = toothWhite)
        }

        // 7. Two stylized black-and-green claw hands gripping the card edge
        val leftClaw = Path().apply {
            moveTo(w * 0.22f, h * 0.84f)
            lineTo(w * 0.32f, h * 0.80f)
            lineTo(w * 0.35f, h * 0.94f)
            lineTo(w * 0.29f, h * 0.98f)
            lineTo(w * 0.26f, h * 0.90f)
            lineTo(w * 0.21f, h * 0.97f)
            close()
        }
        drawPath(leftClaw, color = voidBlack)
        drawPath(
            Path().apply {
                moveTo(w * 0.24f, h * 0.85f)
                lineTo(w * 0.31f, h * 0.82f)
                lineTo(w * 0.33f, h * 0.91f)
                lineTo(w * 0.26f, h * 0.89f)
                close()
            },
            color = maskGreen
        )

        val rightClaw = Path().apply {
            moveTo(w * 0.78f, h * 0.84f)
            lineTo(w * 0.68f, h * 0.80f)
            lineTo(w * 0.65f, h * 0.94f)
            lineTo(w * 0.71f, h * 0.98f)
            lineTo(w * 0.74f, h * 0.90f)
            lineTo(w * 0.79f, h * 0.97f)
            close()
        }
        drawPath(rightClaw, color = voidBlack)
        drawPath(
            Path().apply {
                moveTo(w * 0.76f, h * 0.85f)
                lineTo(w * 0.69f, h * 0.82f)
                lineTo(w * 0.67f, h * 0.91f)
                lineTo(w * 0.74f, h * 0.89f)
                close()
            },
            color = maskGreen
        )
    }
}
