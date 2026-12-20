package com.aliothmoon.maafw.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape

/** Draw-time feedback uses the existing interaction source, with no gesture recognizer or layer. */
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
