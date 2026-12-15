package com.aliothmoon.maafw.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape

/** Local press feedback without a scale layer, custom gesture recognizer, or per-row animation. */
fun Modifier.maaClickable(
    enabled: Boolean = true,
    indication: Boolean = true,
    shape: Shape = RectangleShape,
    onClick: () -> Unit,
): Modifier {
    if (!enabled) return semantics { disabled() }
    return clickable(
        interactionSource = null,
        indication = if (indication) MaaPressIndication(shape) else null,
        onClick = onClick,
    )
}
