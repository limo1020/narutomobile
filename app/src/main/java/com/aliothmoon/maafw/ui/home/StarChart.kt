package com.aliothmoon.maafw.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.*
import com.aliothmoon.maafw.theme.*
import kotlinx.coroutines.delay

private val sparkle = Path().apply {
    moveTo(0f, -7f)
    quadraticTo(.8f, -.8f, 6f, 0f)
    quadraticTo(.8f, .8f, 0f, 7f)
    quadraticTo(-.8f, .8f, -6f, 0f)
    quadraticTo(-.8f, -.8f, 0f, -7f)
    close()
}

internal fun DrawScope.drawSpark(at: Offset, color: Color, factor: Float) {
    withTransform({ translate(at.x, at.y); scale(factor, factor, Offset.Zero) }) { drawPath(sparkle, color) }
}

private val constellation = listOf(
    listOf(Offset(18f, 69f), Offset(48f, 35f), Offset(91f, 38f), Offset(76f, 12f)),
    listOf(Offset(48f, 35f), Offset(51f, 61f), Offset(18f, 69f)),
    listOf(Offset(268f, 156f), Offset(290f, 175f), Offset(329f, 151f), Offset(352f, 168f)),
    listOf(Offset(323f, 42f), Offset(350f, 62f), Offset(376f, 26f)),
)
private val meridians = Path().apply {
    moveTo(-30f, 192f); quadraticTo(140f, 57f, 410f, 123f)
    moveTo(-10f, 133f); quadraticTo(109f, 178f, 221f, 118f); quadraticTo(333f, 58f, 405f, 76f)
}
private val arc = Path().apply { moveTo(75f, 196f); quadraticTo(105f, -4f, 344f, 18f) }
private val dotted = Stroke(.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 6f)))

/** A single cached drawing, no bitmap decoding, frame loop or per-task composables. */
@Composable
internal fun StarChart(
    modifier: Modifier, steps: List<StepState> = emptyList(), idle: Boolean = false,
    header: Boolean = false, reveal: () -> Float = { 1f },
) {
    val colors = MaterialTheme.colorScheme
    val base = (LocalOpaqueColorScheme.current ?: colors).background
    val key = colors.primary
    val weak = MaaTheme.palette.switchOff
    val ornament = MaaTheme.themeStyle == ThemeStyle.REFINED
    Spacer(modifier.drawWithCache {
        val k = if (header) minOf(size.width / 390f, size.height / 114f) else minOf(size.width / 390f, size.height / 195f)
        val left = (size.width - 390f * k) / 2f
        val top = if (header) 0f else (size.height - 195f * k) / 2f
        val points = Array(steps.size) { orbitPoint(it, steps.size) }
        val active = steps.indexOf(StepState.Active)
        val radius = when { steps.size > 192 -> 1.35f; steps.size > 36 -> 1.65f; else -> 2.15f }
        onDrawBehind {
            clipRect {
                withTransform({ translate(left, top); scale(k, k, Offset.Zero) }) {
                    if (ornament) {
                        repeat(if (header) 65 else 105) { i ->
                            val pos = Offset((128 * i * i + 23 * i + 67) % 389f, (i * 7 * i + 53 * i + 15) % 186f)
                            if (i % 15 == 0) drawSpark(pos, key, .39f)
                            else drawCircle(weak, .45f + (i % 5) * .13f, pos, .38f + .06f * (i % 7))
                        }
                        drawPath(meridians, weak, .35f, style = dotted)
                        drawPath(arc, weak, .25f, style = Stroke(.75f))
                        for (group in constellation) {
                            for (i in group.indices) {
                                if (i > 0) drawLine(key, group[i-1], group[i], .8f, alpha = .52f)
                                drawCircle(key, 1.5f, group[i], .85f)
                            }
                        }
                        val moon = if (header) Offset(223f, 36f) else Offset(264f, 53f)
                        val s = if (header) .86f else 1.07f
                        drawCircle(key, 30.5f*s, moon)
                        drawCircle(base, 28.5f*s, moon + Offset(11.6f, -5.5f)*s)
                        drawSpark(moon + Offset(14f, -6f)*s, key, .78f*s)
                        drawSpark(moon + Offset(27f, 7f)*s, key, .45f*s)
                    }
                    for (i in 1 until points.size) {
                        val live = !idle && steps[i] != StepState.Pending
                        drawLine(if (live) key else colors.outline, points[i-1], points[i], 1.4f)
                    }
                    for (i in points.indices) {
                        val tint = when (steps[i]) {
                            StepState.Failed -> colors.error
                            StepState.Pending -> weak
                            else -> key
                        }
                        drawCircle(base, radius + 1.05f, points[i])
                        drawCircle(if (idle) weak else tint, radius, points[i])
                    }
                    if (active >= 0) {
                        val p = points[active]
                        val factor = if (points.size > 36) .72f else 1f
                        drawCircle(base, 8f * factor, p)
                        drawSpark(p, key, factor * (.7f + .55f * reveal()))
                    }
                }
            }
        }
    })
}

@Composable
internal fun StarSequence(steps: List<StepState>, visible: Boolean, modifier: Modifier, idle: Boolean = false) {
    // Keep the last drawing during a tab swipe. Hidden progress can't restart the release timer.
    var retained by remember { mutableStateOf<List<StepState>?>(null) }
    if (visible) SideEffect { retained = steps }
    else LaunchedEffect(Unit) {
        if (retained != null) { delay(5_000L); retained = null }
    }
    val shown = (if (visible) steps else retained) ?: return Spacer(modifier)
    val active = shown.indexOf(StepState.Active)
    val animate = visible && active >= 0 && !rememberReduceMotion()
    val reveal = remember { Animatable(1f) }
    if (animate) LaunchedEffect(active) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(ManMotion.fadeMs, easing = ManMotion.settle))
    }
    StarChart(modifier, shown, idle, reveal = { if (animate) reveal.value else 1f })
}
