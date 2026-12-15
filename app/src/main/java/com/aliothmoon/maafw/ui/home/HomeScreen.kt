package com.aliothmoon.maafw.ui.home

import com.aliothmoon.maafw.settings.search.SettingAnchors
import com.aliothmoon.maafw.ui.settings.search.SettingSearchTarget
import com.aliothmoon.maafw.ui.settings.search.anchorRevealToken
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import com.aliothmoon.maafw.theme.NightInk
import com.aliothmoon.maafw.theme.Sunlight
import com.aliothmoon.maafw.ui.components.LineIcon
import com.aliothmoon.maafw.ui.components.SectionLabel
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.ui.text.style.TextOverflow
import com.aliothmoon.maafw.runner.RunnerPhase
import com.aliothmoon.maafw.runner.isBusy
import com.aliothmoon.maafw.ui.tasks.RunStatusCard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aliothmoon.maafw.BuildConfig
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.domain.DiagnosticSeverity
import com.aliothmoon.maafw.domain.OverlayControlMode
import com.aliothmoon.maafw.domain.RemoteBackend
import com.aliothmoon.maafw.domain.ResolvedEnvironment
import com.aliothmoon.maafw.domain.RunMode
import com.aliothmoon.maafw.privileged.SystemPermission
import com.aliothmoon.maafw.project.ProjectState
import com.aliothmoon.maafw.privileged.PrivilegedServiceState
import com.aliothmoon.maafw.session.ServiceStatus
import com.aliothmoon.maafw.session.SessionIntent
import com.aliothmoon.maafw.session.StatusTone
import com.aliothmoon.maafw.runner.screenSize
import com.aliothmoon.maafw.session.SessionUiState
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.i18n.asString
import com.aliothmoon.maafw.ui.i18n.diagnosticsSummaryUiText
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.theme.MaaIcons
import com.aliothmoon.maafw.ui.components.MaaButton
import com.aliothmoon.maafw.ui.components.MaaOutlinedButton
import com.aliothmoon.maafw.ui.components.MaaSemanticOutlinedButton
import com.aliothmoon.maafw.ui.components.LocalCardRowBleed
import com.aliothmoon.maafw.ui.components.MaaCard
import com.aliothmoon.maafw.ui.components.cardRowClickable
import com.aliothmoon.maafw.ui.components.MaaDiagnosticList
import com.aliothmoon.maafw.ui.components.MaaInfoRow
import com.aliothmoon.maafw.ui.components.MaaLabeledControlRow
import com.aliothmoon.maafw.ui.components.MaaSingleChoiceFlow
import com.aliothmoon.maafw.ui.components.MaaSwitch
import com.aliothmoon.maafw.ui.components.MaaSwitchRow
import com.aliothmoon.maafw.settings.SettingsIntent
import com.aliothmoon.maafw.settings.UpdatePanelState
import com.aliothmoon.maafw.ui.components.maaClickable

/** 首页先展示当前配置和本轮执行状态，低频操作按需展开。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: SessionUiState,
    onIntent: (SessionIntent) -> Unit,
    update: UpdatePanelState,
    onSettingsIntent: (SettingsIntent) -> Unit,
    modifier: Modifier = Modifier,
    onOpenTasks: () -> Unit = {},
) {
    // 取 app 标签（profile 的 app.label）而非 PI 的 name：后者是 PI 自己的标识符，不是对外呈现的名字
    val context = LocalContext.current
    val appLabel = remember(context) {
        context.applicationInfo.loadLabel(context.packageManager).toString()
    }
    val inset = MaaTheme.style.pagePadding
    val colors = MaterialTheme.colorScheme
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val twoColumns = screen.screenWidthDp >= 640
    val columnWidth = screen.screenWidthDp * (if (twoColumns) 0.46f else 1f)
    val compact = columnWidth < 350 * androidx.compose.ui.platform.LocalDensity.current.fontScale
    val overview: @Composable () -> Unit = {
        // One pre-rendered skyline. No blur, animation, per-frame drawing or per-task decoding.
        Box(Modifier.fillMaxWidth().background(colors.surface)) {
            Image(
                painterResource(R.drawable.man_skyline), null,
                Modifier.fillMaxWidth().heightIn(max = 202.dp).aspectRatio(420f / 156f)
                    .align(Alignment.BottomCenter),
                contentScale = ContentScale.FillBounds,
            )
            Row(
                Modifier.padding(start = inset, top = if (compact) 8.dp else 15.dp).fillMaxWidth(0.52f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (appLabel == "MAN") {
                    Icon(painterResource(R.drawable.man_signature), appLabel,
                        modifier = Modifier.size(if (compact) 58.dp else 72.dp, 20.dp), tint = colors.onSurface)
                } else {
                    Text(appLabel, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f, fill = false), maxLines = 1)
                }
                ServiceStatusIndicator(state.serviceStatus)
            }
        }
        HomeTaskSection(state, onIntent, onOpenTasks, compact)
        if (state.runner.phase.isBusy || state.runner.latestResult != null) {
            Box(Modifier.padding(start = inset, end = inset, top = 12.dp)) {
                RunStatusCard(state.runner, onShowProblems = onOpenTasks, problemsLabel = R.string.home_view_tasks)
            }
        }
    }
    val options: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabel(stringResource(R.string.home_common_settings))
            androidx.compose.material3.Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    if (BuildConfig.MAFW_FOREGROUND_ALLOWED) {
                        SettingSearchTarget(SettingAnchors.RUN_MODE) { RunModeSwitchCard(state, onIntent) }
                        OptionDivider()
                    }
                    if (state.runMode == RunMode.BACKGROUND) {
                        MaaSwitchRow(
                            label = stringResource(R.string.power_saving),
                            icon = R.drawable.man_battery,
                            checked = state.lowPowerMode, enabled = !state.configurationLocked,
                            onCheckedChange = { onIntent(SessionIntent.SetLowPowerMode(it)) },
                        )
                        OptionDivider()
                        MaaSwitchRow(
                            label = stringResource(R.string.home_close_game),
                            icon = R.drawable.man_power,
                            checked = state.closeAppAfterTask,
                            onCheckedChange = { onIntent(SessionIntent.SetCloseAppAfterTask(it)) },
                        )
                        OptionDivider()
                    }
                    KeepAwakeCard(state.keepAwake, onIntent)
                }
            }
            if (state.runMode == RunMode.FOREGROUND) {
                SettingSearchTarget(SettingAnchors.FOREGROUND_RESOLUTION) { ForegroundResolutionCard(onIntent) }
                SettingSearchTarget(SettingAnchors.OVERLAY_MODE) { OverlayModeCard(state, onIntent) }
            }
            SettingSearchTarget(SettingAnchors.RESOURCE) { ResourceCard(state, onIntent) }
            state.environment?.takeIf { it.controllerCandidates.size >= 2 }?.let { environment ->
                SettingSearchTarget(SettingAnchors.CONTROLLER) { ControllerCard(environment, state, onIntent) }
            }
            SettingSearchTarget(SettingAnchors.PERMISSIONS) { PermissionCard(state, onIntent) }
            MaaCard(
                title = stringResource(R.string.home_app_and_updates),
                leading = { LineIcon(R.drawable.man_info) },
                collapsible = true, initiallyExpanded = false,
                summary = BuildConfig.VERSION_NAME,
            ) {
                OverviewCard(state)
                UpdateSection(update, onSettingsIntent)
            }
            ProjectDiagnosticsCard(state)
        }
    }
    if (twoColumns) {
        Row(modifier.fillMaxSize()) {
            Column(Modifier.weight(0.46f).verticalScroll(rememberScrollState())) { overview() }
            Column(Modifier.weight(0.54f).verticalScroll(rememberScrollState())) { options() }
        }
    } else {
        Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            overview()
            options()
        }
    }
}

@Composable
private fun OptionDivider() = HorizontalDivider(
    modifier = Modifier.padding(start = 32.dp), thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant,
)

@Composable
private fun HomeTaskSection(
    state: SessionUiState,
    onIntent: (SessionIntent) -> Unit,
    onOpenTasks: () -> Unit,
    compact: Boolean,
) {
    val busy = state.runner.phase.isBusy
    val active = state.activeConfiguration
    val gutter = if (compact) 16.dp else 22.dp
    Column(
        Modifier.fillMaxWidth().background(NightInk)
            .padding(start = gutter, end = gutter, top = 1.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().maaClickable(onClick = onOpenTasks).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(active?.name ?: stringResource(R.string.config_select),
                    color = Color.White,
                    style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val detail = listOfNotNull(
                    if (compact) null else state.environment?.resource?.label,
                    stringResource(R.string.tasks_enabled_count, active?.tasks?.count { it.effectiveEnabled } ?: 0),
                    if (state.runMode == RunMode.BACKGROUND)
                        stringResource(R.string.preview_fps_target, state.effectiveFrameRate).replace(" ", "\u00A0") else null,
                )
                Text(detail.joinToString("   ·   "), style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFC0CDE6), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!compact) Text(stringResource(R.string.home_view_tasks), style = MaterialTheme.typography.labelMedium,
                    color = Color.White, maxLines = 1)
                Icon(MaaIcons.ChevronRight, if (compact) stringResource(R.string.home_view_tasks) else null,
                    tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        MaaButton(
            onClick = { onIntent(if (busy) SessionIntent.Stop else SessionIntent.Start()) },
            enabled = if (busy) state.runner.phase != RunnerPhase.Stopping else state.canStart,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Sunlight, contentColor = NightInk,
                disabledContainerColor = Color(0xFF344361), disabledContentColor = Color(0xFFCCD4E4),
            ),
        ) {
            Icon(if (busy) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (busy) R.string.runner_stop else R.string.runner_start),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun OverviewCard(
    state: SessionUiState,
) {
    // 分辨率展示用设备真实屏幕尺寸（Misc.getScreenSize），与前后台 / 虚拟屏偏好无关
    val context = LocalContext.current
    val screen = remember(context) { screenSize(context) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MaaInfoRow(
            stringResource(R.string.home_display_resolution),
            "${screen.width} × ${screen.height}",
        )
        MaaInfoRow(stringResource(R.string.settings_version), BuildConfig.VERSION_NAME)
        MaaLabeledControlRow(
            label = stringResource(R.string.home_service_status),
            labelStyle = MaterialTheme.typography.bodyMedium,
            labelColor = MaterialTheme.colorScheme.onSurface,
            trailing = { ServiceStatusIndicator(status = state.serviceStatus) },
        )
    }
}

@Composable
private fun ServiceStatusIndicator(status: ServiceStatus) {
    val color = when (status.tone) {
        StatusTone.Primary -> MaterialTheme.colorScheme.primary
        StatusTone.Warning -> MaaTheme.palette.warning.content
        StatusTone.Error -> MaterialTheme.colorScheme.error
        StatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .size(MaaDesignTokens.IconSize.dotMd)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = status.text.asString(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
    }
}


@Composable
private fun PermissionCard(state: SessionUiState, onIntent: (SessionIntent) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val access = state.remoteAccess
    // 特权进程在线时这几项都能就地代授，按钮文案跟着换：点下去不跳系统页
    val requestText = stringResource(
        if (state.privilegedServiceConnected) {
            R.string.permission_quick_grant
        } else {
            R.string.permission_request
        },
    )
    MaaCard(
        title = stringResource(R.string.permission_section),
        leading = { LineIcon(R.drawable.man_shield) },
        collapsible = true,
        initiallyExpanded = !state.remoteAccessGranted || !state.privilegedServiceConnected,
        revealToken = anchorRevealToken(SettingAnchors.PERMISSIONS),
    ) {
        PermissionRow(
            label = if (access.configuredBackend == RemoteBackend.SHIZUKU) {
                stringResource(R.string.permission_external_service)
            } else {
                access.configuredBackend.display
            },
            granted = state.remoteAccessGranted,
            loading = state.remoteAccessGranting,
            onRequest = { onIntent(SessionIntent.RequestRemoteAccess) },
        )

        ServiceActionButtons(state, onIntent)
        ExpandToggle(expanded = expanded, onToggle = { expanded = !expanded })

        if (expanded) {
            // 行间不再另加间距：每行已经定高 32dp，再叠 8dp 会把五行拉得比卡片其余部分都松
            Column {
                PermissionRow(
                    label = stringResource(R.string.permission_overlay),
                    granted = state.systemPermissions.overlay,
                    requestText = requestText,
                    onRequest = {
                        onIntent(SessionIntent.RequestSystemPermission(SystemPermission.Overlay))
                    },
                )
                PermissionRow(
                    label = stringResource(R.string.permission_storage),
                    granted = state.systemPermissions.storage,
                    requestText = requestText,
                    onRequest = {
                        onIntent(SessionIntent.RequestSystemPermission(SystemPermission.Storage))
                    },
                )
                PermissionRow(
                    label = stringResource(R.string.permission_battery),
                    granted = state.systemPermissions.batteryWhitelist,
                    grantedText = stringResource(R.string.permission_battery_added),
                    requestText = requestText,
                    onRequest = {
                        onIntent(
                            SessionIntent.RequestSystemPermission(SystemPermission.BatteryWhitelist),
                        )
                    },
                )
                PermissionRow(
                    label = stringResource(R.string.permission_accessibility),
                    granted = state.systemPermissions.accessibility,
                    requestText = requestText,
                    onRequest = {
                        onIntent(SessionIntent.RequestSystemPermission(SystemPermission.Accessibility))
                    },
                )
                PermissionRow(
                    label = stringResource(R.string.permission_notification),
                    granted = state.systemPermissions.notification,
                    requestText = requestText,
                    onRequest = {
                        onIntent(SessionIntent.RequestSystemPermission(SystemPermission.Notification))
                    },
                )
                Text(
                    text = stringResource(R.string.permission_keepalive_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = MaaDesignTokens.Spacing.sm),
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onRequest: () -> Unit,
    loading: Boolean = false,
    grantedText: String = stringResource(R.string.permission_granted),
    requestText: String = stringResource(R.string.permission_request),
) {
    MaaLabeledControlRow(
        modifier = Modifier.height(MaaDesignTokens.RowHeight.compact),
        label = label,
        labelStyle = MaterialTheme.typography.bodyMedium,
        trailing = {
            TextButton(
                onClick = onRequest,
                enabled = !granted && !loading,
                modifier = Modifier.height(MaaDesignTokens.RowHeight.compact),
                contentPadding = PaddingValues(horizontal = MaaDesignTokens.Spacing.sm),
                // 已授权是状态而不是「不可用」，禁用态仍按主色显示
                colors = ButtonDefaults.textButtonColors(
                    disabledContentColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(MaaDesignTokens.IconSize.md),
                        strokeWidth = MaaDesignTokens.Border.marker,
                    )
                } else {
                    Text(if (granted) grantedText else requestText)
                }
            }
        },
    )
}

@Composable
private fun ExpandToggle(
    expanded: Boolean,
    onToggle: () -> Unit,
    @StringRes expandLabel: Int = R.string.permission_expand,
    @StringRes collapseLabel: Int = R.string.permission_collapse,
) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cardRowClickable(LocalCardRowBleed.current, onClick = onToggle)
            .padding(vertical = MaaDesignTokens.Spacing.xs),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(if (expanded) collapseLabel else expandLabel),
            style = MaterialTheme.typography.bodySmall,
            color = tint,
        )
        Icon(
            imageVector = if (expanded) MaaIcons.ChevronUp else MaaIcons.ChevronDown,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(MaaDesignTokens.IconSize.sm),
        )
    }
}

/** 辅助服务的连接入口，集中在权限管理区。 */
@Composable
private fun ServiceActionButtons(state: SessionUiState, onIntent: (SessionIntent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md)) {
        val connected = state.privilegedServiceConnected
        // 连接中图标位换转圈；颜色跟 LocalContentColor 才能吃到禁用态透明度
        val connecting = state.privilegedService == PrivilegedServiceState.Connecting
        // 对齐 MaaMeow：描边跟内容同语义色，不用默认灰描边；断开是破坏性动作压一档透明度
        val semantic = MaterialTheme.colorScheme.primary
        MaaSemanticOutlinedButton(
            onClick = { onIntent(SessionIntent.TogglePrivilegedService) },
            // 连接中不给点：这时候再发一次 bind 只会把状态搅乱
            enabled = !connecting,
            semantic = semantic,
            contentAlpha = if (connected) 0.82f else 1f,
            borderAlpha = if (connected) 0.45f else 0.55f,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
        ) {
            if (connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(MaaDesignTokens.IconSize.md),
                    strokeWidth = MaaDesignTokens.Border.marker,
                    color = LocalContentColor.current,
                )
            } else {
                Icon(
                    imageVector = if (connected) Icons.Outlined.LinkOff else Icons.Outlined.Link,
                    contentDescription = null,
                    modifier = Modifier.size(MaaDesignTokens.IconSize.md),
                )
            }
            Box(Modifier.size(MaaDesignTokens.Spacing.sm))
            Text(
                stringResource(
                    if (connected) R.string.home_service_disconnect else R.string.home_service_connect,
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/** 项目加载失败或有诊断时才出现；正常态不占版面 */
@Composable
private fun ProjectDiagnosticsCard(state: SessionUiState) {
    val project = state.projectState
    val diagnostics = state.visibleDiagnostics
    if (project is ProjectState.Ready && diagnostics.isEmpty()) return
    MaaCard(title = stringResource(R.string.home_project)) {
        when (project) {
            is ProjectState.Loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md),
            ) {
                CircularProgressIndicator(modifier = Modifier.padding(MaaDesignTokens.Spacing.xs))
                Text(
                    stringResource(R.string.home_project_loading),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            is ProjectState.Error -> {
                Text(
                    text = stringResource(R.string.home_project_load_failed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                MaaDiagnosticList(project.diagnostics.take(5))
            }

            is ProjectState.Ready -> {
                var expanded by remember { mutableStateOf(false) }
                val errors = diagnostics.count { it.severity == DiagnosticSeverity.Error }
                Text(
                    text = diagnosticsSummaryUiText(diagnostics.size, errors).asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (errors > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                // 摘要只有条数，哪条出了问题得点开看；默认收起，免得几十条把首页撑长
                ExpandToggle(
                    expanded = expanded,
                    onToggle = { expanded = !expanded },
                    expandLabel = R.string.home_diagnostics_expand,
                    collapseLabel = R.string.home_diagnostics_collapse,
                )
                if (expanded) {
                    MaaDiagnosticList(diagnostics, showSeverity = true)
                }
            }
        }
    }
}

@Composable
private fun RunModeSwitchCard(state: SessionUiState, onIntent: (SessionIntent) -> Unit) {
    MaaLabeledControlRow(
        label = stringResource(R.string.settings_run_mode),
        leading = { LineIcon(R.drawable.man_layers) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(if (state.runMode == RunMode.BACKGROUND)
                        R.string.settings_run_mode_background else R.string.settings_run_mode_foreground),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MaaSwitch(
                    checked = state.runMode == RunMode.BACKGROUND,
                    enabled = !state.configurationLocked,
                    onCheckedChange = { onIntent(SessionIntent.SetRunMode(if (it) RunMode.BACKGROUND else RunMode.FOREGROUND)) },
                )
            }
        },
    )
}

@Composable
private fun ForegroundResolutionCard(onIntent: (SessionIntent) -> Unit) {
    MaaCard(title = stringResource(R.string.foreground_resolution_title)) {
        Text(
            text = stringResource(R.string.foreground_resolution_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
        ) {
            MaaButton(
                onClick = { onIntent(SessionIntent.ApplyForegroundResolution) },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.foreground_resolution_apply), maxLines = 1)
            }
            MaaOutlinedButton(
                onClick = { onIntent(SessionIntent.ResetForegroundResolution) },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.foreground_resolution_reset), maxLines = 1)
            }
        }
    }
}

@Composable
private fun OverlayModeCard(state: SessionUiState, onIntent: (SessionIntent) -> Unit) {
    MaaCard(title = stringResource(R.string.settings_overlay_mode)) {
        MaaSingleChoiceFlow(
            options = listOf(
                OverlayControlMode.FLOAT_BALL to stringResource(R.string.settings_overlay_mode_ball),
                OverlayControlMode.ACCESSIBILITY to stringResource(R.string.settings_overlay_mode_accessibility),
            ),
            selected = state.overlayControlMode,
            enabled = !state.configurationLocked,
            onSelect = { onIntent(SessionIntent.SetOverlayControlMode(it)) },
        )
        Text(
            text = when (state.overlayControlMode) {
                OverlayControlMode.FLOAT_BALL -> stringResource(R.string.settings_overlay_mode_hint_ball)
                OverlayControlMode.ACCESSIBILITY ->
                    stringResource(R.string.settings_overlay_mode_hint_accessibility)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // 点了先过校验（后端 + 主屏比例），过了也只给一句「还没做好」
        MaaOutlinedButton(
            onClick = { onIntent(SessionIntent.ShowOverlay) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.settings_overlay_show))
        }
    }
}

/**
 * controller 选择：PI 声明了不止一个 Adb controller 才出（如本地客户端与云游戏各一个），调用方判断；
 * 形态与 [ResourceCard] 一致
 */
@Composable
private fun ControllerCard(
    environment: ResolvedEnvironment,
    state: SessionUiState,
    onIntent: (SessionIntent) -> Unit,
) {
    MaaCard(
        title = stringResource(R.string.settings_controller),
        collapsible = true,
        initiallyExpanded = false,
        summary = environment.controller.label,
        // 默认收起：搜索落到这张卡时得先展开，否则只闪一下标题
        revealToken = anchorRevealToken(SettingAnchors.CONTROLLER),
    ) {
        MaaSingleChoiceFlow(
            options = environment.controllerCandidates.map { it.name to it.label },
            selected = environment.controller.name,
            enabled = !state.configurationLocked,
            onSelect = { onIntent(SessionIntent.SelectController(it)) },
        )
    }
}

/**
 * 资源选择：MaaSingleChoiceFlow（描边胶囊，与悬浮窗/主题等单选项一致）
 */
@Composable
private fun ResourceCard(state: SessionUiState, onIntent: (SessionIntent) -> Unit) {
    MaaCard(
        title = stringResource(R.string.settings_resource),
        leading = { LineIcon(R.drawable.man_server) },
        collapsible = true,
        initiallyExpanded = false,
        summary = state.environment?.resource?.label,
        revealToken = anchorRevealToken(SettingAnchors.RESOURCE),
    ) {
        val environment = state.environment
        val candidates = environment?.resourceCandidates.orEmpty()
        if (candidates.isEmpty()) {
            Text(
                text = stringResource(R.string.settings_no_resources),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            MaaSingleChoiceFlow(
                options = candidates.map { it.name to it.label },
                selected = environment?.resource?.name ?: "",
                enabled = !state.configurationLocked,
                onSelect = { onIntent(SessionIntent.SelectResource(it)) },
            )
        }
    }
}
