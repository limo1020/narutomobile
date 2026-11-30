package com.aliothmoon.maafw.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class RefinedThemeTest {
    private fun assertReadable(foreground: Color, background: Color) {
        val light = maxOf(foreground.luminance(), background.luminance())
        val dark = minOf(foreground.luminance(), background.luminance())
        assertTrue("Text contrast must be at least 4.5", (light + 0.05f) / (dark + 0.05f) >= 4.5f)
    }

    @Test
    fun textAndActionsRemainReadableInBothModes() {
        for (scheme in listOf(RefinedLight, RefinedDark)) {
            assertReadable(scheme.onSurface, scheme.surface)
            assertReadable(scheme.onSurfaceVariant, scheme.surface)
            assertReadable(scheme.primary, scheme.surface)
            assertReadable(scheme.onPrimary, scheme.primary)
            assertReadable(scheme.secondary, scheme.background)
        }
    }

    @Test
    fun logColorsRemainReadableOnLightAndDarkSurfaces() {
        for ((palette, scheme) in listOf(RefinedLightPalette to RefinedLight, RefinedDarkPalette to RefinedDark)) {
            for (tone in listOf(palette.success, palette.warning, palette.info, palette.neutral)) {
                assertReadable(tone.content, scheme.surface)
            }
        }
    }
}
