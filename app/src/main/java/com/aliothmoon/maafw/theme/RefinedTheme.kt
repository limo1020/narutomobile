package com.aliothmoon.maafw.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.aliothmoon.maafw.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** H · 天文台。保留 REFINED 存储值，沿用用户已选的深浅模式。 */
private fun observatory(dark: Boolean) = (if (dark) darkColorScheme() else lightColorScheme()).run {
    val canvas = if (dark) Color(0xFF101A2E) else Color(0xFFEFF3FB)
    val rail = if (dark) Color(0xFF0B1425) else Color(0xFFE3EAF5)
    val sheet = if (dark) Color(0xFF1A263D) else Color(0xFFDFE8F4)
    val raised = if (dark) Color(0xFF1D2D48) else Color(0xFFE8EEF8)
    val control = if (dark) Color(0xFF24324B) else Color(0xFFDAE4F2)
    val ink = if (dark) Color(0xFFF0F4FC) else Color(0xFF192846)
    val sub = if (dark) Color(0xFFBAC5DC) else Color(0xFF505E79)
    val accent = if (dark) Color(0xFFFFDC96) else Color(0xFF35507E)
    val danger = if (dark) Color(0xFFFF998F) else Color(0xFFA33138)
    copy(
        primary = accent, onPrimary = if (dark) canvas else Color.White,
        primaryContainer = if (dark) Color(0xFF24324B) else Color(0xFFDAE4F2), onPrimaryContainer = accent,
        secondary = sub, onSecondary = canvas, secondaryContainer = raised, onSecondaryContainer = ink,
        tertiary = sub, onTertiary = canvas, tertiaryContainer = raised, onTertiaryContainer = ink,
        background = canvas, onBackground = ink, surface = sheet, onSurface = ink,
        surfaceVariant = raised, onSurfaceVariant = sub, surfaceContainerLowest = rail,
        surfaceDim = canvas, surfaceBright = control, surfaceContainerLow = sheet,
        surfaceContainer = sheet, surfaceContainerHigh = raised, surfaceContainerHighest = control,
        surfaceTint = Color.Transparent, inverseSurface = ink, inverseOnSurface = canvas,
        inversePrimary = if (dark) Color(0xFF35507E) else Color(0xFFFFDC96),
        outline = if (dark) Color(0xFF53627E) else Color(0xFFA9B7CC),
        outlineVariant = if (dark) Color(0xFF2B3953) else Color(0xFFD0D9E7),
        error = danger, onError = if (dark) canvas else Color.White,
        errorContainer = if (dark) Color(0xFF412835) else Color(0xFFF8E5E8), onErrorContainer = danger,
    )
}
internal val RefinedLight = observatory(false)
internal val RefinedDark = observatory(true)
private fun tones(dark: Boolean): MaaPalette {
    val scheme = if (dark) RefinedDark else RefinedLight
    val neutral = MaaTone(scheme.onSurfaceVariant, scheme.surfaceVariant)
    val success = if (dark) Color(0xFF8FD9BD) else Color(0xFF1F674E)
    val warning = if (dark) Color(0xFFF5BD86) else Color(0xFF7D4D1F)
    return MaaPalette(
        success = MaaTone(success, success.copy(alpha = .10f)),
        warning = MaaTone(warning, warning.copy(alpha = .10f)),
        info = neutral, violet = neutral, neutral = neutral,
        switchOff = if (dark) Color(0xFF9DAEC6) else Color(0xFF596E88),
    )
}
internal val RefinedLightPalette = tones(false)
internal val RefinedDarkPalette = tones(true)

// Noto Serif SC, OFL. Only headline glyphs ship with the app, system fallback handles custom names.
private val atlasFont = FontFamily(Font(R.font.man_observatory, FontWeight.SemiBold))
private fun display(size: Int, line: Int, tracking: Float = .5f) =
    type(size, line, FontWeight.SemiBold, tracking).copy(fontFamily = atlasFont)

internal val RefinedTypography = Typography.copy(
    headlineLarge = display(32, 42),
    headlineMedium = display(28, 38),
    headlineSmall = display(24, 34),
    titleLarge = display(19, 28),
    titleMedium = display(16, 24),
    titleSmall = type(14, 20, FontWeight.Medium),
    bodyLarge = type(14, 20), bodyMedium = type(14, 20), bodySmall = type(13, 18),
    labelLarge = type(14, 20, FontWeight.Medium), labelMedium = type(13, 18),
    labelSmall = type(12, 16),
)
private fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) =
    androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.SansSerif, fontSize = size.sp,
        fontWeight = weight, lineHeight = line.sp, letterSpacing = tracking.sp, fontFeatureSettings = "tnum")
internal object ManType {
    val logo = display(19, 28)
    val hero = display(36, 50, 1.6f)
    val medium = display(32, 44, 1.2f)
    val compact = display(28, 40, 1f)
    val small = display(22, 32)
    val tab = display(12, 18)
    val alarm = display(52, 64)
    val time = type(12, 16).copy(fontFamily = FontFamily.Monospace)
    val log = type(13, 20).copy(fontFamily = FontFamily.Monospace)
    val numeric = type(14, 20).copy(fontFamily = FontFamily.Monospace)
}
internal object ManMotion {
    const val pressScale = .985f
    const val fadeMs = 155
    const val liftMs = 210
    val settle = androidx.compose.animation.core.CubicBezierEasing(.22f,.75f,.25f,1f)
}
