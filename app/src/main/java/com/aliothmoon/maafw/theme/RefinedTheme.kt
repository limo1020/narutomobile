package com.aliothmoon.maafw.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 靛蓝用于操作，琥珀色强调主入口。 */
internal val NightInk = Color(0xFF172440)
internal val Sunlight = Color(0xFFFFC46B)

internal val RefinedLight = lightColorScheme(
    primary = Color(0xFF29467F), onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EBFA), onPrimaryContainer = Color(0xFF18325E),
    secondary = Color(0xFF445473), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9EDF5), onSecondaryContainer = Color(0xFF28374F),
    tertiary = Color(0xFF5D5185), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE9EDF5), onTertiaryContainer = Color(0xFF28374F),
    background = Color(0xFFF6F7FB), onBackground = Color(0xFF16223A),
    surface = Color.White, onSurface = Color(0xFF16223A),
    surfaceVariant = Color(0xFFEBEFF7), onSurfaceVariant = Color(0xFF58657D),
    surfaceDim = Color(0xFFDDE2EF), surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8F9FD),
    surfaceContainer = Color(0xFFEFF2FA), surfaceContainerHigh = Color(0xFFE9EDF5),
    surfaceContainerHighest = Color(0xFFDEE4F2),
    outline = Color(0xFFB7C1D4), outlineVariant = Color(0xFFDFE4EF),
    error = Color(0xFFAF3D42), onError = Color.White,
    errorContainer = Color(0xFFF9E9EA), onErrorContainer = Color(0xFF7E252C),
)

internal val RefinedDark = darkColorScheme(
    primary = Color(0xFFB4CBFF), onPrimary = Color(0xFF0D244C),
    primaryContainer = Color(0xFF28406C), onPrimaryContainer = Color(0xFFDFE9FF),
    secondary = Color(0xFFBBC9E3), onSecondary = Color(0xFF1F2E47),
    secondaryContainer = Color(0xFF2A3A58), onSecondaryContainer = Color(0xFFDFE7FB),
    tertiary = Color(0xFFBBC9E3), onTertiary = Color(0xFF1F2E47),
    tertiaryContainer = Color(0xFF2A3A58), onTertiaryContainer = Color(0xFFDFE7FB),
    background = Color(0xFF101626), onBackground = Color(0xFFEBEFFB),
    surface = Color(0xFF192237), onSurface = Color(0xFFEBEFFB),
    surfaceVariant = Color(0xFF212F49), onSurfaceVariant = Color(0xFFB4BFD7),
    surfaceDim = Color(0xFF101626), surfaceBright = Color(0xFF314462),
    surfaceContainerLowest = Color(0xFF0C1121), surfaceContainerLow = Color(0xFF121B2E),
    surfaceContainer = Color(0xFF202A40), surfaceContainerHigh = Color(0xFF212F49),
    surfaceContainerHighest = Color(0xFF384666),
    outline = Color(0xFF687A98), outlineVariant = Color(0xFF2D3B55),
    error = Color(0xFFF0A4A9), onError = Color(0xFF5C2028),
    errorContainer = Color(0xFF582D34), onErrorContainer = Color(0xFFFFDBDF),
)

internal val RefinedLightPalette = MaaPalette(
    success = MaaTone(Color(0xFF2B558D), Color(0xFFE5EDFA)),
    warning = MaaTone(Color(0xFF85540F), Color(0xFFFFF1D6)),
    info = MaaTone(Color(0xFF29467F), Color(0xFFE3EBFA)),
    violet = MaaTone(Color(0xFF5D5185), Color(0xFFEBEFF7)),
    neutral = MaaTone(Color(0xFF58657D), Color(0xFFEBEFF7)),
    switchOff = Color(0xFF8896B2),
)

internal val RefinedDarkPalette = MaaPalette(
    success = MaaTone(Color(0xFFA8C7FD), Color(0xFF243859)),
    warning = MaaTone(Color(0xFFFFC66D), Color(0xFF493621)),
    info = MaaTone(Color(0xFFB4CBFF), Color(0xFF28406C)),
    violet = MaaTone(Color(0xFFBBC9E3), Color(0xFF2A3A58)),
    neutral = MaaTone(Color(0xFFB4BFD7), Color(0xFF212F49)),
    switchOff = Color(0xFFB4BFD7),
)

internal val RefinedTypography = Typography.copy(
    headlineLarge = Typography.headlineLarge.copy(fontFamily = FontFamily.SansSerif, fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = Typography.headlineMedium.copy(fontFamily = FontFamily.SansSerif, fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = Typography.headlineSmall.copy(fontFamily = FontFamily.SansSerif, fontSize = 23.sp, lineHeight = 31.sp),
    titleLarge = Typography.titleLarge.copy(fontFamily = FontFamily.SansSerif, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = Typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    bodyLarge = Typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = Typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = Typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = Typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = Typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
)
