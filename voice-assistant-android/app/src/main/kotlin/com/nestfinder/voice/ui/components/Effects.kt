package com.nestfinder.voice.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Fade + slide-up entrance after [delayMs]; used to stagger cards and list rows. */
@Composable
fun Appear(delayMs: Int = 0, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); visible = true }
    AnimatedVisibility(visible, enter = fadeIn(tween(450)) + slideInVertically(tween(500, easing = FastOutSlowInEasing)) { it / 4 }) {
        content()
    }
}

/** Soft dots drifting upwards behind the screen; they speed up and glow when [energy] rises (listening/speaking). */
@Composable
fun Particles(color: Color, energy: Float, modifier: Modifier = Modifier.fillMaxSize()) {
    val seeds = remember { List(28) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }
    val e by animateFloatAsState(energy, tween(700), label = "particleEnergy")
    val latestE by rememberUpdatedState(e)
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            if (last != 0L) time.floatValue += (now - last) / 1_000_000_000f * (0.5f + latestE * 1.8f)
            last = now
        }
    }
    Canvas(modifier) {
        val t = time.floatValue
        seeds.forEachIndexed { i, (sx, sp, ss) ->
            val progress = (t * (0.025f + 0.03f * ss) + sp) % 1f
            val x = size.width * sx + sin(t * 0.6f + sp * 6.283f) * 24.dp.toPx()
            val y = size.height * (1f - progress)
            val a = sin(progress * PI.toFloat()) * (0.22f + 0.3f * e)
            drawCircle(color.copy(alpha = a), radius = (2f + ss * 4f + e * 2f).dp.toPx(), center = Offset(x, y))
        }
    }
}

/** Layered sine waves along the bottom; amplitude rises while the assistant listens, thinks or speaks. */
@Composable
fun AudioWave(color: Color, amplitude: Float, modifier: Modifier = Modifier) {
    val amp by animateFloatAsState(amplitude, tween(500), label = "waveAmp")
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "wavePhase",
    )
    Canvas(modifier) {
        val h = size.height
        listOf(1f to 0.55f, 2f to 0.35f, 3f to 0.2f).forEachIndexed { layer, (speed, alpha) ->
            val path = Path()
            var x = 0f
            while (x <= size.width) {
                val nx = x / size.width
                val envelope = sin(nx * PI.toFloat()) // calm at the edges
                val y = h * 0.6f - sin(nx * 6.283f * (1.2f + layer * 0.5f) + phase * speed) * h * 0.28f * amp * envelope
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 6.dp.toPx()
            }
            drawPath(path, color.copy(alpha = alpha), style = Stroke(width = (3 - layer * 0.6f).dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** Reveals [text] one character at a time. */
@Composable
fun Typewriter(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current) {
    var shown by remember(text) { mutableIntStateOf(0) }
    LaunchedEffect(text) {
        val step = (900L / text.length.coerceAtLeast(1)).coerceIn(6L, 22L)
        while (shown < text.length) { delay(step); shown++ }
    }
    Text(text.take(shown), modifier, style = style)
}

/** "Working on it" with three bouncing dots. */
@Composable
fun ThinkingDots(color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "dots")
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(3) { i ->
            val a by t.animateFloat(
                0.2f, 1f, infiniteRepeatable(tween(450, delayMillis = i * 150, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dot$i",
            )
            Box(Modifier.size(8.dp).alpha(a).background(color, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

/** A rotating gradient ring drawn around whatever is placed inside (avatar, orb). */
@Composable
fun SpinningRing(color: Color, modifier: Modifier = Modifier, durationMs: Int = 3000, stroke: Dp = 3.dp, alpha: Float = 1f) {
    val angle by rememberInfiniteTransition(label = "ring").animateFloat(
        0f, 360f, infiniteRepeatable(tween(durationMs, easing = LinearEasing)), label = "ringAngle",
    )
    Canvas(modifier) {
        val s = stroke.toPx()
        rotate(angle) {
            drawArc(
                Brush.sweepGradient(listOf(Color.Transparent, color.copy(alpha = alpha), Color.Transparent), center),
                startAngle = 0f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(s / 2, s / 2), size = androidx.compose.ui.geometry.Size(size.width - s, size.height - s),
                style = Stroke(width = s, cap = StrokeCap.Round),
            )
        }
    }
}
