package com.aliothmoon.maafw.ui.tasks

import androidx.compose.runtime.LaunchedEffect
import com.aliothmoon.maafw.settings.search.SettingLocation
import com.aliothmoon.maafw.ui.settings.search.pendingSearchLocation
import androidx.activity.compose.BackHandler
import android.graphics.Rect
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.domain.RunMode
import com.aliothmoon.maafw.project.ProjectState
import com.aliothmoon.maafw.runner.DisplayResolution
import com.aliothmoon.maafw.runner.RunLogSnapshot
import com.aliothmoon.maafw.runner.isBusy
import com.aliothmoon.maafw.session.SessionIntent
import com.aliothmoon.maafw.session.SessionUiState
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.ui.components.MaaOutlinedButton
import com.aliothmoon.maafw.ui.pip.LocalIsInPip
import com.aliothmoon.maafw.ui.pip.PipController
import com.aliothmoon.maafw.ui.pip.PipHost
import com.aliothmoon.maafw.ui.pip.PipRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * [previewContent] 由 AppRoot 创建并持有：全屏宿主必须在 pager 之外才能盖住底部 tab 栏，
 * 而 movableContent 要求两处调用点在同一棵组合树里，所以整份预览面的所有权提到了顶层
 * 为 null 表示画面已搬去全屏，这里显示占位
 */
@Composable
fun TasksScreen(
    state: SessionUiState,
    previewSurfaceReady: Boolean,
    previewContent: (@Composable () -> Unit)?,
    /** 用户停留的页是否是本页；画中画只在该页武装（pager 会预组合相邻页，组合≠可见） */
    isActivePage: Boolean,
    /** 本页的面板该不该接返回键：除了停在本页，还得没有二级页盖在上面 */
    backEnabled: Boolean,
    pipOnHome: Boolean,
    /** 取值而不是值：日志面板没开时这一层不该跟着日志频率重组 */
    runLog: () -> RunLogSnapshot,
    onEnterFullscreen: () -> Unit,
    onExportLogs: () -> Unit,
    onIntent: (SessionIntent) -> Unit,
    modifier: Modifier = Modifier,
    requestLogs: Boolean? = null,
    onPanelShown: () -> Unit = {},
) {
    Box(modifier = modifier) {
        when (state.projectState) {
            is ProjectState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            is ProjectState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(MaaDesignTokens.IconSize.xl),
                    )
                    Text(stringResource(R.string.tasks_project_load_failed), color = MaterialTheme.colorScheme.error)
                    MaaOutlinedButton(onClick = { onIntent(SessionIntent.ReloadProject) }) {
                        Text(stringResource(R.string.tasks_reload))
                    }
                }
            }

            is ProjectState.Ready -> TasksContent(
                state = state,
                previewSurfaceReady = previewSurfaceReady,
                previewContent = previewContent,
                isActivePage = isActivePage,
                backEnabled = backEnabled,
                pipOnHome = pipOnHome,
                runLog = runLog,
                requestLogs = requestLogs, onPanelShown = onPanelShown,
                onEnterFullscreen = onEnterFullscreen,
                onExportLogs = onExportLogs,
                onIntent = onIntent,
            )
        }
    }
}

@Composable
internal fun TasksContent(
    state: SessionUiState,
    previewSurfaceReady: Boolean,
    previewContent: (@Composable () -> Unit)?,
    isActivePage: Boolean,
    backEnabled: Boolean,
    pipOnHome: Boolean,
    runLog: () -> RunLogSnapshot,
    onEnterFullscreen: () -> Unit,
    onExportLogs: () -> Unit,
    onIntent: (SessionIntent) -> Unit,
    modifier: Modifier = Modifier,
    requestLogs: Boolean? = null,
    onPanelShown: () -> Unit = {},
) {
    var showQuickOptions by rememberSaveable { mutableStateOf(false) }
    // 设置搜索点中的是快捷面板里的项：面板是本页的局部状态，只能由本页自己打开
    val searchLocation = pendingSearchLocation()
    LaunchedEffect(searchLocation) {
        if (searchLocation == SettingLocation.TasksQuickOptions) showQuickOptions = true
    }

    // 小窗里只让出画面，本页其余部分照常组合——拆掉的话展开时要整页重组，
    // 列表滚动与面板开合也跟着丢
    val pipActive = LocalIsInPip.current

    // 全屏态不用显式排除：预览搬去全屏宿主后 previewContent == null，天然不在武装范围
    val context = LocalContext.current
    val pipHost = context as? PipHost
    val previewResolution = state.previewResolution
    // 坐标只在协程里读：预览随主导航滑动时它逐帧在变，进了组合就是逐帧整页重组 + 跨进程设参数
    val previewBounds = remember { mutableStateOf<Rect?>(null) }
    val pipEligible = pipOnHome &&
            isActivePage &&
            previewContent != null &&
            previewResolution != null &&
            state.runMode == RunMode.BACKGROUND &&
            state.runner.phase.isBusy &&
            previewSurfaceReady &&
            pipHost != null &&
            PipController.isSupported(context)
    val currentEligible by rememberUpdatedState(pipEligible)
    val currentResolution by rememberUpdatedState(previewResolution)
    LaunchedEffect(pipHost) {
        val host = pipHost ?: return@LaunchedEffect
        val activity = host as? android.app.Activity ?: return@LaunchedEffect
        var resolution: DisplayResolution? = null
        var armedEligible: Boolean? = null
        fun arm(enabled: Boolean, sourceRect: Rect?) {
            val res = resolution ?: return
            val request = PipRequest(res, sourceRect)
            host.pipRequest = if (enabled) request else null
            PipController.updateParams(activity, enabled, request)
        }
        try {
            snapshotFlow {
                Triple(currentEligible, currentResolution, if (currentEligible) previewBounds.value else null)
            }.distinctUntilChanged().collectLatest { (eligible, res, bounds) ->
                // 只是坐标在动（主导航滑到一半）就等它停稳再设；开跑、停下这类变化立刻生效
                if (eligible && armedEligible == true && res == resolution) delay(BOUNDS_SETTLE_MS)
                resolution = res
                arm(eligible, bounds)
                armedEligible = eligible
            }
        } finally {
            arm(enabled = false, sourceRect = null)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            // AppRoot 已消费系统栏 inset，内层 Scaffold 不再重复
            contentWindowInsets = WindowInsets(),
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = MaaTheme.style.pagePadding),
            ) {
                val previewStrip: @Composable () -> Unit = {
                    val showFrame = previewContent != null || previewResolution != null || state.runner.phase.isBusy
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(MaaDesignTokens.Separator.thickness, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                            .clickable(enabled = previewContent != null, onClick = onEnterFullscreen)
                            .padding(start = 6.dp, top = 6.dp, end = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (showFrame) CompositionLocalProvider(LocalPreviewCompact provides true) {
                            LivePreview(
                                resolution = state.previewResolution,
                                surfaceReady = previewSurfaceReady,
                                running = state.runner.phase.isBusy,
                                watchdogState = state.watchdogState,
                                content = previewContent.takeUnless { pipActive },
                                onEnterFullscreen = onEnterFullscreen,
                                modifier = Modifier.width(88.dp).height(50.dp),
                                onBoundsChanged = { if (!pipActive) previewBounds.value = it },
                            )
                        }
                        if (!showFrame) {
                            WatchdogStatusBadge(state.watchdogState, compact = true, modifier = Modifier.weight(1f).padding(start = 8.dp))
                            Text(stringResource(R.string.preview_fps_target, state.effectiveFrameRate),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.preview_game), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            WatchdogStatusBadge(state.watchdogState, compact = true)
                            Text(
                                stringResource(R.string.preview_fps_target, state.effectiveFrameRate),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (showFrame) Icon(Icons.Outlined.OpenInFull, stringResource(R.string.preview_open_fullscreen),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
                val controls: @Composable () -> Unit = {
                    RunnerToggleButton(
                        state = state,
                        quickOptionsOpen = showQuickOptions,
                        onIntent = onIntent,
                        onToggleQuickOptions = { showQuickOptions = !showQuickOptions },
                        modifier = Modifier.fillMaxWidth().padding(vertical = MaaDesignTokens.Spacing.sm),
                    )
                }
                val landscape = androidx.compose.ui.platform.LocalConfiguration.current.let {
                    it.screenWidthDp >= 600 && it.screenHeightDp < 520 && !pipActive
                }
                Row(
                    Modifier.fillMaxSize().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (landscape) {
                        Column(
                            Modifier.weight(0.43f).fillMaxSize()
                                .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            previewStrip()
                            controls()
                        }
                    }
                    Column(Modifier.weight(if (landscape) 0.57f else 1f)) {
                        TaskWorkspace(
                            state = state,
                            runLog = runLog,
                            onExportLogs = onExportLogs,
                            onIntent = onIntent,
                            showLogToggle = true,
                            requestLogs = requestLogs, onPanelShown = onPanelShown,
                            backEnabled = backEnabled,
                            modifier = Modifier.weight(1f),
                            preview = if (landscape) null else previewStrip,
                        )
                        if (!landscape) controls()
                    }
                }
            }
        }
        BackHandler(enabled = showQuickOptions && backEnabled) { showQuickOptions = false }
        if (showQuickOptions) {
            TasksQuickOptionsPanel(
                state = state,
                onIntent = onIntent,
                onDismiss = { showQuickOptions = false },
            )
        }
    }
}

/** 主导航滑动时预览坐标逐帧在变；停稳这么久才把它设给系统 */
private const val BOUNDS_SETTLE_MS = 150L
