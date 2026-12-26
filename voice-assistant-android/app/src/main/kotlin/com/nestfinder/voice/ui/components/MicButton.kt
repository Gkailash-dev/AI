package com.nestfinder.voice.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nestfinder.voice.Phase

/**
 * The assistant's "orb": a large button whose colour, glow and animation reflect the current [Phase].
 * Listening = expanding ripples, processing = spinner, speaking = sound bars, idle = slow breathing glow.
 */
@Composable
fun VoiceOrb(phase: Phase, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 220.dp, level: Float = 0f) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        when (phase) {
            Phase.IDLE -> scheme.primary
            Phase.LISTENING -> Color(0xFFE53935)
            Phase.PROCESSING -> Color(0xFFF9A825)
            Phase.SPEAKING -> Color(0xFF00897B)
            Phase.ERROR -> scheme.error
        },
        animationSpec = tween(450), label = "orbColor",
    )
    val infinite = rememberInfiniteTransition(label = "orb")
    val ripple by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "ripple")
    val breathe by infinite.animateFloat(
        0.96f, 1.04f, infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe",
    )
    val press by animateFloatAsState(
        if (phase == Phase.LISTENING) 1.08f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "listenScale",
    )

    // Follows the real voice: quick enough to feel live, smoothed so it doesn't jitter.
    val voice by animateFloatAsState(if (phase == Phase.LISTENING) level else 0f, spring(stiffness = Spring.StiffnessMedium), label = "voice")

    val description = when (phase) {
        Phase.IDLE -> "Start listening"
        Phase.LISTENING -> "Listening. Tap to stop"
        Phase.PROCESSING -> "Processing. Tap to cancel"
        Phase.SPEAKING -> "Speaking. Tap to stop"
        Phase.ERROR -> "Error. Tap to try again"
    }

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        // Glow + ripples behind the button
        Canvas(Modifier.size(size)) {
            val center = Offset(this.size.width / 2, this.size.height / 2)
            val base = this.size.minDimension * 0.27f
            // soft glow
            drawCircle(
                Brush.radialGradient(listOf(container.copy(alpha = 0.35f), Color.Transparent), center, this.size.minDimension / 2),
                radius = this.size.minDimension / 2 * (if (phase == Phase.IDLE) breathe else 1f), center = center,
            )
            if (phase == Phase.LISTENING) {
                drawCircle(container.copy(alpha = 0.30f), radius = base + (this.size.minDimension / 2 - base) * voice, center = center)
            }
            if (phase == Phase.LISTENING || phase == Phase.SPEAKING) {
                repeat(3) { i ->
                    val p = (ripple + i / 3f) % 1f
                    drawCircle(
                        container.copy(alpha = (1f - p) * 0.45f),
                        radius = base + (this.size.minDimension / 2 - base) * p, center = center,
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }
            }
        }

        SpinningRing(
            container, Modifier.size(size * 0.62f),
            durationMs = when (phase) { Phase.PROCESSING -> 1200; Phase.LISTENING -> 2200; else -> 5000 },
            stroke = 4.dp, alpha = if (phase == Phase.IDLE) 0.55f else 1f,
        )

        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = container,
            contentColor = Color.White,
            shadowElevation = 10.dp,
            modifier = Modifier
                .size(size * 0.5f)
                .scale(if (phase == Phase.IDLE) breathe else press + voice * 0.18f)
                .semantics { contentDescription = description },
        ) {
            Box(
                Modifier.background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent))),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(phase, animationSpec = tween(250), label = "orbIcon") { p ->
                    Box(Modifier.size(size * 0.5f), contentAlignment = Alignment.Center) {
                        when (p) {
                            Phase.PROCESSING -> CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.size(size * 0.22f))
                            Phase.LISTENING -> Icon(Icons.Filled.Stop, null, Modifier.size(size * 0.24f))
                            Phase.SPEAKING -> SoundBars(Modifier.size(size * 0.26f))
                            Phase.ERROR -> Icon(Icons.Filled.ErrorOutline, null, Modifier.size(size * 0.24f))
                            Phase.IDLE -> Icon(Icons.Filled.Mic, null, Modifier.size(size * 0.26f))
                        }
                    }
                }
            }
        }
    }
}

/** Five bars bouncing at different speeds, shown while the assistant talks. */
@Composable
private fun SoundBars(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "bars")
    val periods = listOf(520, 380, 640, 450, 560)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        periods.forEachIndexed { i, ms ->
            val h by t.animateFloat(
                0.25f, 1f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bar$i",
            )
            Box(
                Modifier.width(7.dp).fillMaxHeight(h).background(Color.White, RoundedCornerShape(50)),
            )
        }
    }
}
