package com.aliothmoon.maafw.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 中性的冷灰表面，以蓝灰标记操作；语义色只用于真实状态。 */
internal val RefinedLight = lightColorScheme(
    primary = Color(0xFF355E7A), onPrimary = Color.White,
    primaryContainer = Color(0xFFE4EDF4), onPrimaryContainer = Color(0xFF24445D),
    secondary = Color(0xFF5B6D7C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9EEF2), onSecondaryContainer = Color(0xFF344653),
    tertiary = Color(0xFF586A79), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE9EEF2), onTertiaryContainer = Color(0xFF344653),
    background = Color(0xFFF4F6F8), onBackground = Color(0xFF202A35),
    surface = Color.White, onSurface = Color(0xFF202A35),
    surfaceVariant = Color(0xFFEBEFF3), onSurfaceVariant = Color(0xFF657180),
    surfaceDim = Color(0xFFE5EAF0), surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8FAFB),
    surfaceContainer = Color(0xFFF0F3F6), surfaceContainerHigh = Color(0xFFE9EEF2),
    surfaceContainerHighest = Color(0xFFE0E7ED),
    outline = Color(0xFFC7D0D9), outlineVariant = Color(0xFFDDE3E9),
    error = Color(0xFFAF3D42), onError = Color.White,
    errorContainer = Color(0xFFF9E9EA), onErrorContainer = Color(0xFF7E252C),
)

internal val RefinedDark = darkColorScheme(
    primary = Color(0xFFA7C8DF), onPrimary = Color(0xFF15354B),
    primaryContainer = Color(0xFF304B60), onPrimaryContainer = Color(0xFFD6E8F5),
    secondary = Color(0xFFB3C2CE), onSecondary = Color(0xFF253540),
    secondaryContainer = Color(0xFF32424F), onSecondaryContainer = Color(0xFFDCE6ED),
    tertiary = Color(0xFFB3C2CE), onTertiary = Color(0xFF253540),
    tertiaryContainer = Color(0xFF32424F), onTertiaryContainer = Color(0xFFDCE6ED),
    background = Color(0xFF151B22), onBackground = Color(0xFFE8EDF2),
    surface = Color(0xFF1D252E), onSurface = Color(0xFFE8EDF2),
    surfaceVariant = Color(0xFF2A3541), onSurfaceVariant = Color(0xFFA7B3C0),
    surfaceDim = Color(0xFF151B22), surfaceBright = Color(0xFF35414D),
    surfaceContainerLowest = Color(0xFF10161C), surfaceContainerLow = Color(0xFF19212A),
    surfaceContainer = Color(0xFF222C36), surfaceContainerHigh = Color(0xFF2A3541),
    surfaceContainerHighest = Color(0xFF34414E),
    outline = Color(0xFF63717F), outlineVariant = Color(0xFF35424F),
    error = Color(0xFFF0A4A9), onError = Color(0xFF5C2028),
    errorContainer = Color(0xFF582D34), onErrorContainer = Color(0xFFFFDBDF),
)

internal val RefinedLightPalette = MaaPalette(
    success = MaaTone(Color(0xFF297353), Color(0xFFE7F2EC)),
    warning = MaaTone(Color(0xFF8B601B), Color(0xFFF6EEDD)),
    info = MaaTone(Color(0xFF355E7A), Color(0xFFE4EDF4)),
    violet = MaaTone(Color(0xFF586A79), Color(0xFFEBEFF3)),
    neutral = MaaTone(Color(0xFF657180), Color(0xFFEBEFF3)),
    switchOff = Color(0xFF8D9AA7),
)

internal val RefinedDarkPalette = MaaPalette(
    success = MaaTone(Color(0xFF93CCAD), Color(0xFF253D33)),
    warning = MaaTone(Color(0xFFE3C182), Color(0xFF493C27)),
    info = MaaTone(Color(0xFFA7C8DF), Color(0xFF304B60)),
    violet = MaaTone(Color(0xFFB3C2CE), Color(0xFF32424F)),
    neutral = MaaTone(Color(0xFFA7B3C0), Color(0xFF2A3541)),
    switchOff = Color(0xFFA7B3C0),
)

internal val RefinedTypography = Typography.copy(
    headlineLarge = Typography.headlineLarge.copy(fontFamily = FontFamily.SansSerif, fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = Typography.headlineMedium.copy(fontFamily = FontFamily.SansSerif, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = Typography.headlineSmall.copy(fontFamily = FontFamily.SansSerif, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = Typography.titleLarge.copy(fontFamily = FontFamily.SansSerif, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = Typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = Typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = Typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = Typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
    labelSmall = Typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
)
