package com.aliothmoon.maafw.ui.components

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.aliothmoon.maafw.theme.MaaDesignTokens.Media
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.aliothmoon.maafw.runner.DisplayResolution
import com.aliothmoon.maafw.runner.PreviewTouchMarker

/**
 * 把注入到虚拟屏的触点画在预览上
 *
 * marker 坐标在虚拟屏坐标系，按 [resolution] 映射到画布；随存活时长淡出
 */
@Composable
fun MaaTouchOverlay(
    markers: List<PreviewTouchMarker>,
    resolution: DisplayResolution,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val now = SystemClock.elapsedRealtime()
        val maxX = (resolution.width - 1).coerceAtLeast(1)
        val maxY = (resolution.height - 1).coerceAtLeast(1)

        markers.forEach { marker ->
            val age = (now - marker.createdAtMs).coerceAtLeast(0L)
            val progress = (age / PreviewTouchMarker.TTL_MS.toFloat()).coerceIn(0f, 1f)
            val alpha = 1f - progress
            if (alpha <= 0f) return@forEach
            val color = if (marker.contact > 0) Media.manualTouch else Media.scriptTouch

            val center = Offset(
                x = size.width * marker.x.coerceIn(0, maxX) / maxX.toFloat(),
                y = size.height * marker.y.coerceIn(0, maxY) / maxY.toFloat(),
            )

            when (marker.action) {
                MotionEvent.ACTION_DOWN -> {
                    drawCircle(
                        color = color.copy(alpha = alpha * 0.85f),
                        radius = 6.dp.toPx() + 6.dp.toPx() * progress,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    drawCircle(Media.onBackdrop.copy(alpha = alpha), 2.dp.toPx(), center)
                }

                MotionEvent.ACTION_MOVE -> {
                    drawCircle(color.copy(alpha = alpha * 0.65f), 3.dp.toPx(), center)
                    drawCircle(Media.onBackdrop.copy(alpha = alpha), 1.dp.toPx(), center)
                }

                MotionEvent.ACTION_UP -> {
                    drawCircle(
                        color = color.copy(alpha = alpha * 0.7f),
                        radius = 8.dp.toPx() + 6.dp.toPx() * progress,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
        }
    }
}
