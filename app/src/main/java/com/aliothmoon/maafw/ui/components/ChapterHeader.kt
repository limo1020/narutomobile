package com.aliothmoon.maafw.ui.components

import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import com.aliothmoon.maafw.R
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.theme.ThemeStyle
import com.aliothmoon.maafw.ui.home.StarChart

/** Shared chapter heading. Leave short, split-screen and landscape windows to the controls. */
@Composable
internal fun ChapterHeader(@StringRes title: Int, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val window = LocalConfiguration.current
    val sky = MaaTheme.themeStyle == ThemeStyle.REFINED && window.screenHeightDp >= 610
    val height = when {
        !sky -> 52.dp
        window.screenHeightDp < 750 -> 84.dp
        else -> 112.dp
    }
    Box(modifier.fillMaxWidth().height(height)) {
        if (sky) StarChart(Modifier.fillMaxSize(), header = true)
        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(bottom = if (sky) 6.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) { actions() }
        }
        HorizontalDivider(Modifier.align(Alignment.BottomStart), thickness = MaaDesignTokens.Separator.thickness,
            color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun ChapterMark() {
    if (MaaTheme.themeStyle == ThemeStyle.REFINED) {
        Icon(painterResource(R.drawable.ic_notification), null, Modifier.size(MaaDesignTokens.IconSize.sm),
            tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(MaaDesignTokens.Spacing.sm))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChapterMark()
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = {
            MaaIconButton(onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.common_back))
            }
        },
        actions = actions,
    )
}
