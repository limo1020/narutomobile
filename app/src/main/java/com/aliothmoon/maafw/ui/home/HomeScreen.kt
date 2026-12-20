package com.aliothmoon.maafw.ui.home

import com.aliothmoon.maafw.settings.search.SettingAnchors
import com.aliothmoon.maafw.ui.settings.search.SettingSearchTarget
import com.aliothmoon.maafw.ui.settings.search.anchorRevealToken
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aliothmoon.maafw.service.ScreenOffRun
import com.aliothmoon.maafw.service.ScreenRunStatus
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch
import com.aliothmoon.maafw.runner.RunLogSnapshot
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import com.aliothmoon.maafw.ui.components.LineIcon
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
import com.aliothmoon.maafw.privileged.direct.DirectAccess
import com.aliothmoon.maafw.privileged.direct.DirectRecovery
import com.aliothmoon.maafw.ui.components.DirectDialog
import com.aliothmoon.maafw.ui.components.DirectPairingRow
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
    onOpenLogs: () -> Unit = onOpenTasks,
    onOpenArchive: () -> Unit = onOpenLogs,
    onPreview: () -> Unit = onOpenTasks,
    visible: Boolean = true,
    runLog: () -> RunLogSnapshot = { RunLogSnapshot.EMPTY },
) {
    // 取 app 标签（profile 的 app.label）而非 PI 的 name：后者是 PI 自己的标识符，不是对外呈现的名字
    val context = LocalContext.current
    val appLabel = remember(context) {
        context.applicationInfo.loadLabel(context.packageManager).toString()
    }
    val inset = MaaTheme.style.pagePadding
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val showing = visible && lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val busy = state.runner.phase.isBusy
    val reduce = com.aliothmoon.maafw.theme.rememberReduceMotion()
    val optionsY = remember { mutableIntStateOf(0) }
    val permissionsY = remember { mutableIntStateOf(0) }
    val aboutY = remember { mutableIntStateOf(0) }
    fun jump(offset: Int) {
        scope.launch { if (reduce) scroll.scrollTo(offset) else scroll.animateScrollTo(offset) }
    }
    var lastRun by remember(state.runner.presentation?.executionId) { mutableStateOf(true) }
    val initialTasks = remember(state.runner.presentation?.executionId) { state.activeConfiguration?.tasks }
    val view = remember(state.runner, state.activeConfiguration, lastRun) {
        overviewOf(state.runner, state.activeConfiguration, lastRun && initialTasks == state.activeConfiguration?.tasks)
    }
    LaunchedEffect(busy) { if (busy) scroll.scrollTo(0) }
    val options: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = inset).onPlaced { optionsY.intValue = it.positionInParent().y.toInt() }.padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.home_common_settings), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f))
                if (view.showingRun && !busy) TextButton({ lastRun = false; jump(0) }) { Text(stringResource(R.string.metal_back)) }
            }
            androidx.compose.material3.Surface(
                shape = MaterialTheme.shapes.medium,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth()) {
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
                            label = stringResource(R.string.direct_offscreen),
                            icon = R.drawable.man_clock,
                            checked = state.screenOffRun, enabled = !state.configurationLocked,
                            onCheckedChange = { onIntent(SessionIntent.SetScreenOffRun(it)) },
                        )
                        val screenStatus by ScreenOffRun.status.collectAsStateWithLifecycle()
                        val hint = when {
                            !state.screenOffRun -> R.string.direct_offscreen_disabled
                            screenStatus == ScreenRunStatus.LockFailed -> R.string.direct_lock_failed
                            screenStatus == ScreenRunStatus.Denied -> R.string.direct_offscreen_error
                            screenStatus == ScreenRunStatus.DisplayOff -> R.string.direct_offscreen_suspended
                            state.keepAwake.enabled -> R.string.direct_offscreen_hint
                            screenStatus == ScreenRunStatus.Held -> R.string.direct_offscreen_held
                            android.os.Build.VERSION.SDK_INT >= 37 -> R.string.direct_lock_hint
                            else -> R.string.direct_offscreen_ready
                        }
                        Text(stringResource(hint), color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = MaaDesignTokens.Spacing.xxl, bottom = MaaDesignTokens.Spacing.sm))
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
                    if (state.runMode == RunMode.FOREGROUND) {
                        Text(stringResource(R.string.direct_offscreen_foreground), color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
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
            val detail = listOfNotNull(state.environment?.resource?.label, if (state.runMode == RunMode.BACKGROUND)
                stringResource(R.string.preview_fps_target, state.effectiveFrameRate) else null)
            if (detail.isNotEmpty()) Text(detail.joinToString("   ·   "), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            Box(Modifier.onPlaced { permissionsY.intValue = it.positionInParent().y.toInt() }) {
                SettingSearchTarget(SettingAnchors.PERMISSIONS) { PermissionCard(state, onIntent, onSettingsIntent) }
            }
            Spacer(Modifier.height(0.dp).onPlaced { aboutY.intValue = it.positionInParent().y.toInt() })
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
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        val available = maxHeight
        val compact = available < 560.dp
        val permissions = { jump(optionsY.intValue + permissionsY.intValue) }
        Column(Modifier.widthIn(max = if (wide) 1240.dp else 620.dp).fillMaxSize().verticalScroll(scroll)) {
            // Keep the first running viewport for the queue and journal. Options stay scrollable.
            Column(Modifier.fillMaxWidth().heightIn(min = if (busy && !wide) available else 0.dp)) {
                HomeToolbar(appLabel, busy, compact, onPreview, onOpenArchive, { jump(optionsY.intValue) },
                    permissions, { jump(optionsY.intValue + aboutY.intValue) },
                    lockExecutionId = state.runner.activeExecution?.executionId?.takeIf {
                        android.os.Build.VERSION.SDK_INT >= 37 && state.runner.phase == RunnerPhase.Running &&
                            state.screenOffRun && state.runMode == RunMode.BACKGROUND && state.privilegedServiceConnected
                    })
                RunHero(state, view, onIntent, onOpenTasks, permissions, showing, wide, available)
                Column(Modifier.fillMaxWidth().padding(horizontal = inset)) {
                    HorizontalDivider(thickness = MaaDesignTokens.Separator.thickness, color = colors.outlineVariant)
                    if (view.showingRun) {
                        HomeJournal(view, runLog, onOpenLogs, onOpenTasks, wide, compact)
                        if (!busy || wide) HorizontalDivider(thickness = MaaDesignTokens.Separator.thickness, color = colors.outlineVariant)
                    }
                    if (!busy && state.runner.latestResult != null && (!view.showingRun ||
                            state.runner.latestResult is com.aliothmoon.maafw.runner.ExecutionResult.Failed)) {
                        RunStatusCard(state.runner, onShowProblems = onOpenLogs)
                    }
                }
            }
            options()
        }
    }
}

@Composable
private fun OptionDivider() = HorizontalDivider(
    modifier = Modifier.padding(start = MaaDesignTokens.RowHeight.compact), thickness = MaaDesignTokens.Separator.thickness,
    color = MaterialTheme.colorScheme.outlineVariant,
)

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
private fun PermissionCard(state: SessionUiState, onIntent: (SessionIntent) -> Unit, settings: (SettingsIntent) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val access = state.remoteAccess
    // 特权进程在线时这几项都能就地代授，按钮文案跟着换：点下去不跳系统页
    val requestText = stringResource(
        if (state.privilegedServiceConnected && access.configuredBackend != RemoteBackend.DIRECT) {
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
        if (access.configuredBackend == RemoteBackend.DIRECT) {
            DirectPairingRow(state)
        } else PermissionRow(
            label = if (access.configuredBackend == RemoteBackend.SHIZUKU) {
                stringResource(R.string.permission_external_service)
            } else {
                access.configuredBackend.display
            },
            granted = state.remoteAccessGranted,
            loading = state.remoteAccessGranting,
            onRequest = { onIntent(SessionIntent.RequestRemoteAccess) },
        )

        if (access.configuredBackend == RemoteBackend.SHIZUKU && !state.remoteAccessGranted && DirectAccess.supported) {
            TextButton({ settings(SettingsIntent.SetBackend(RemoteBackend.DIRECT)) }, enabled = !state.configurationLocked) {
                Text(stringResource(R.string.direct_quick))
            }
        }
        if (access.configuredBackend != RemoteBackend.DIRECT || state.remoteAccessGranted) {
            ServiceActionButtons(state, onIntent)
        }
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
        val direct by DirectAccess.state.collectAsStateWithLifecycle()
        val recovery by DirectRecovery.state.collectAsStateWithLifecycle()
        val quickStart = !connected && state.remoteAccess.configuredBackend == RemoteBackend.DIRECT &&
            direct.paired && recovery.enabled
        var showHelp by remember(state.remoteAccess.configuredBackend) { mutableStateOf(false) }
        if (showHelp && !connected) {
            DirectDialog(direct, state.privilegedService) { showHelp = false }
        }
        // 连接中图标位换转圈；颜色跟 LocalContentColor 才能吃到禁用态透明度
        val connecting = state.privilegedService == PrivilegedServiceState.Connecting
        // 对齐 MaaMeow：描边跟内容同语义色，不用默认灰描边；断开是破坏性动作压一档透明度
        val semantic = MaterialTheme.colorScheme.primary
        MaaSemanticOutlinedButton(
            onClick = {
                if (quickStart) {
                    DirectAccess.startByUser { result -> showHelp = result.error != null }
                } else onIntent(SessionIntent.TogglePrivilegedService)
            },
            // 连接中不给点：这时候再发一次 bind 只会把状态搅乱
            enabled = !connecting && !recovery.changing && !direct.busy,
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
                    when {
                        connected -> R.string.home_service_disconnect
                        quickStart -> R.string.recovery_start
                        else -> R.string.home_service_connect
                    },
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
