package com.aliothmoon.maafw.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** 只缩放绘制层，点击范围与相邻布局不移动；系统关闭动画时遵循系统动画时长。 */
@Composable
internal fun Modifier.maaButtonFeedback(source: InteractionSource, enabled: Boolean): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (enabled && pressed) 0.99f else 1f,
        animationSpec = tween(if (enabled && pressed) 65 else 120),
        label = "buttonPress",
    )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        translationY = (1f - scale.value) * 70f * density
    }
}
