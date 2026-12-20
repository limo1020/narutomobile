package com.aliothmoon.maafw.ui.tasks

import com.aliothmoon.maafw.settings.search.SettingAnchors
import com.aliothmoon.maafw.ui.settings.search.SettingSearchTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.domain.RunMode
import com.aliothmoon.maafw.runner.RunnerPhase
import com.aliothmoon.maafw.runner.isBusy
import com.aliothmoon.maafw.session.SessionIntent
import com.aliothmoon.maafw.session.SessionUiState
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.ui.components.MaaButton
import androidx.compose.material3.LocalContentColor
import com.aliothmoon.maafw.ui.components.MaaOutlinedButton
import com.aliothmoon.maafw.ui.components.MaaSemanticOutlinedButton
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.theme.ThemeStyle
import com.aliothmoon.maafw.ui.components.MaaCheckbox
import com.aliothmoon.maafw.ui.components.MaaSingleChoiceFlow
import com.aliothmoon.maafw.runner.TaskExecutionLimits

/**
 * 底部启停条
 *
 * 次级按钮按内容取宽而不参与等分：它只是入口，剩下的宽度都该留给主操作
 * 面板的开合态由调用方持有——面板要盖满整屏，得挂在 Screen 的根 Box 上
 */
@Composable
internal fun RunnerToggleButton(
    state: SessionUiState,
    quickOptionsOpen: Boolean,
    onIntent: (SessionIntent) -> Unit,
    onToggleQuickOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val phase = state.runner.phase
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md),
        ) {
            val toggleModifier = Modifier.weight(1f).heightIn(min = 50.dp)
            if (phase.isBusy) {
                MaaSemanticOutlinedButton(
                    onClick = { onIntent(SessionIntent.Stop) },
                    semantic = MaterialTheme.colorScheme.primary,
                    filled = MaaTheme.themeStyle == ThemeStyle.REFINED,
                    enabled = phase != RunnerPhase.Stopping,
                    modifier = toggleModifier,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    if (phase == RunnerPhase.Preparing || phase == RunnerPhase.Stopping) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = if (MaaTheme.themeStyle == ThemeStyle.REFINED)
                                LocalContentColor.current else MaterialTheme.colorScheme.primary,
                        )
                        Box(Modifier.size(MaaDesignTokens.Spacing.sm))
                    }
                    if (phase == RunnerPhase.Running) {
                        Icon(Icons.Filled.Stop, null, modifier = Modifier.size(21.dp))
                        Box(Modifier.size(5.dp))
                    }
                    Text(
                        stringResource(
                            when (phase) {
                                RunnerPhase.Preparing -> R.string.runner_preparing_stop
                                RunnerPhase.Stopping -> R.string.runner_stopping
                                else -> R.string.runner_stop
                            },
                        ),
                    )
                }
            } else {
                // 前台模式灰显但仍可点：点了走 Start，由 SessionViewModel 拦下并给提示
                val foregroundBlocked = state.runMode == RunMode.FOREGROUND
                MaaButton(
                    onClick = { onIntent(SessionIntent.Start()) },
                    enabled = state.canStart,
                    colors = if (foregroundBlocked) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                            contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = toggleModifier,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(21.dp))
                    Box(Modifier.size(5.dp))
                    Text(stringResource(R.string.runner_start), maxLines = 1)
                }
            }
            // 面板展开时强调快捷入口。
            val accent = if (quickOptionsOpen) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            MaaOutlinedButton(
                onClick = onToggleQuickOptions,
                modifier = Modifier.heightIn(min = 50.dp),
                contentPadding = PaddingValues(horizontal = MaaDesignTokens.Spacing.md),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                border = BorderStroke(
                    MaaDesignTokens.Border.selected,
                    if (quickOptionsOpen) accent else MaterialTheme.colorScheme.outline,
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.man_sliders),
                    contentDescription = null,
                    modifier = Modifier.size(MaaDesignTokens.IconSize.sm),
                )
                Box(Modifier.size(MaaDesignTokens.Spacing.xs))
                Text(text = stringResource(R.string.runner_quick_options), maxLines = 1)
            }
        }
        if (!phase.isBusy && (state.resumableTask != null || state.catchUp != null)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm)) {
                state.resumableTask?.let { point ->
                    MaaOutlinedButton(
                        onClick = { onIntent(SessionIntent.Start(startFromTask = point)) },
                        enabled = state.canStart,
                        contentPadding = PaddingValues(horizontal = MaaDesignTokens.Spacing.sm),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.runner_resume_current), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (state.catchUp == null) Text(
                            point.label,
                            modifier = Modifier.weight(1f).padding(start = MaaDesignTokens.Spacing.md),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                com.aliothmoon.maafw.ui.components.CatchUpButton(state, onIntent, Modifier.weight(1f), outlined = true)
            }
        }
    }
}

/**
 * 贴着启停条弹出的快捷操作面板
 *
 * 不用 [com.aliothmoon.maafw.ui.components.MaaSheet]：那是模态底部抽屉，用在选配置、看日志
 * 这类要占满注意力的场面。这里要的恰恰相反——一张贴着按钮的小卡，点外面就走
 *
 * 只放已经接通的动作。运行模式决定息屏与控制层只出现其中一个：两者互斥（docs/privileged-runtime.md §7.2）
 */
@Composable
internal fun TasksQuickOptionsPanel(
    state: SessionUiState,
    onIntent: (SessionIntent) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.30f))
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
    ) {
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = MaaDesignTokens.Spacing.lg,
                    end = MaaDesignTokens.Spacing.lg,
                    bottom = PanelBottomInset + if ((state.resumableTask != null || state.catchUp != null) && !state.runner.phase.isBusy)
                        48.dp + MaaDesignTokens.Spacing.sm else 0.dp,
                )
                // 吞掉卡片上的点击，否则会穿到下面的 scrim 上把自己关掉
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {}),
            shape = RoundedCornerShape(MaaTheme.style.radii.card),
            color = com.aliothmoon.maafw.theme.LocalOpaqueColorScheme.current?.surface ?: MaterialTheme.colorScheme.surface,
            shadowElevation = MaaTheme.style.cardElevation,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(MaaDesignTokens.Spacing.md),
                verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
            ) {
                GroupLabel(stringResource(R.string.quick_actions_title))
                // 运行日志不在这儿：入口已经在配置行右侧，同一个动作不留两处
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
                ) {
                    when (state.runMode) {
                        // 前台模式没有虚拟屏，屏保与「关目标应用」两格都无从谈起
                        RunMode.BACKGROUND -> {
                            ActionTile(
                                icon = Icons.Outlined.PowerSettingsNew,
                                label = stringResource(R.string.quick_action_screen_saver),
                                accent = MaterialTheme.colorScheme.tertiary,
                                onClick = {
                                    onDismiss()
                                    onIntent(SessionIntent.ShowScreenSaver)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            ActionTile(
                                icon = Icons.AutoMirrored.Outlined.ExitToApp,
                                label = stringResource(R.string.quick_action_close_app),
                                accent = MaterialTheme.colorScheme.error,
                                onClick = {
                                    onDismiss()
                                    onIntent(SessionIntent.CloseTargetApp)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        RunMode.FOREGROUND -> ActionTile(
                            icon = Icons.Outlined.Layers,
                            label = stringResource(R.string.settings_overlay_show),
                            accent = MaterialTheme.colorScheme.tertiary,
                            onClick = {
                                onDismiss()
                                onIntent(SessionIntent.ShowOverlay)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
                ) {
                    ActionTile(
                        icon = Icons.Outlined.Refresh,
                        label = stringResource(R.string.settings_reload_project),
                        accent = MaterialTheme.colorScheme.secondary,
                        enabled = !state.configurationLocked,
                        onClick = {
                            onDismiss()
                            onIntent(SessionIntent.ReloadProject)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (state.runMode == RunMode.BACKGROUND) {
                        ActionTile(
                            icon = Icons.Outlined.PhotoCamera,
                            label = stringResource(R.string.quick_action_screenshot),
                            accent = MaterialTheme.colorScheme.secondary,
                            onClick = {
                                onDismiss()
                                onIntent(SessionIntent.CaptureVirtualDisplay)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                GroupLabel(stringResource(R.string.quick_settings_title))
                if (state.runMode == RunMode.BACKGROUND) {
                    SettingSearchTarget(SettingAnchors.SCREEN_SAVER) {
                        SettingToggleRow(
                            icon = Icons.Outlined.Nightlight,
                            label = stringResource(R.string.settings_screen_saver_auto),
                            checked = state.screenSaverEnabled,
                            onCheckedChange = { onIntent(SessionIntent.SetScreenSaverEnabled(it)) },
                        )
                    }
                    SettingSearchTarget(SettingAnchors.CLOSE_APP_AFTER_TASK) {
                        SettingToggleRow(
                            icon = Icons.Outlined.Cancel,
                            label = stringResource(R.string.quick_setting_close_app_after_task),
                            checked = state.closeAppAfterTask,
                            onCheckedChange = { onIntent(SessionIntent.SetCloseAppAfterTask(it)) },
                        )
                    }
                }
                SettingSearchTarget(SettingAnchors.TOUCH_PREVIEW) {
                    SettingToggleRow(
                        icon = Icons.Outlined.TouchApp,
                        label = stringResource(R.string.quick_setting_touch_preview),
                        checked = state.touchPreviewEnabled,
                        onCheckedChange = { onIntent(SessionIntent.SetTouchPreviewEnabled(it)) },
                    )
                }
                SettingSearchTarget(SettingAnchors.RECOVER_AFTER_FAILURE) {
                    Column {
                        SettingToggleRow(
                            icon = Icons.Outlined.Refresh,
                            label = stringResource(R.string.quick_setting_recover_after_failure),
                            checked = state.recoverAfterFailure,
                            enabled = !state.configurationLocked,
                            onCheckedChange = { onIntent(SessionIntent.SetRecoverAfterFailure(it)) },
                        )
                        Text(
                            text = stringResource(if (state.recoverAfterFailure)
                                R.string.quick_setting_recover_after_failure_on
                            else R.string.quick_setting_recover_after_failure_off),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = MaaDesignTokens.IconSize.sm + MaaDesignTokens.Spacing.md),
                        )
                    }
                }
                SettingSearchTarget(SettingAnchors.TASK_TIMEOUT) {
                    Column(verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.xs)) {
                        Text(stringResource(R.string.quick_setting_task_timeout), style = MaterialTheme.typography.labelLarge)
                        MaaSingleChoiceFlow(
                            options = (TaskExecutionLimits.presets + state.taskTimeoutMinutes).distinct().sorted().map {
                                it to stringResource(R.string.quick_task_timeout_value, it)
                            },
                            selected = state.taskTimeoutMinutes,
                            enabled = !state.configurationLocked,
                            onSelect = { onIntent(SessionIntent.SetTaskTimeoutMinutes(it)) },
                        )
                        Text(
                            stringResource(R.string.quick_task_timeout_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
    )
}

/** 面板离底的距离：让开下面那条启停条，否则会盖住自己的入口 */
private val PanelBottomInset = 72.dp

/** 动作块高度；比一行文字略高，两块并排时才不显得挤 */
private val ActionTileHeight = 44.dp

/** 行高跟随文字，高字号下允许标签折行。 */
@Composable
private fun ActionTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tint = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = ActionTileHeight),
        shape = RoundedCornerShape(MaaTheme.style.radii.inner),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(MaaDesignTokens.IconSize.sm),
                tint = tint,
            )
            Text(text = label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
        }
    }
}

/** 勾选框缩到 20dp 并解除 48dp 最小触控：整行都可点，触控目标由行本身提供 */
private val CompactCheckboxSize = 20.dp

/**
 * 整行可点，不要求用户去够右边那个小方框
 *
 * 这里用 Checkbox 而设置页同一项用 Switch——面板是密排的快捷入口，Switch 的宽度会把
 * 每行撑高一档。破了「一个领域动作只有一副形态」（docs/design-system.md §4.4），是有意的
 */
@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .heightIn(min = 42.dp)
            .padding(horizontal = 6.dp, vertical = MaaDesignTokens.Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(MaaDesignTokens.IconSize.sm),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            MaaCheckbox(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.size(CompactCheckboxSize),
            )
        }
    }
}
