package com.aliothmoon.maafw.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.aliothmoon.maafw.service.RunForegroundService
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aliothmoon.maafw.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aliothmoon.maafw.domain.RemoteBackend
import com.aliothmoon.maafw.privileged.PrivilegedServiceState
import com.aliothmoon.maafw.privileged.direct.DirectAccess
import com.aliothmoon.maafw.privileged.direct.DirectRecovery
import com.aliothmoon.maafw.ui.components.DirectDialog
import com.aliothmoon.maafw.i18n.asString
import com.aliothmoon.maafw.project.ProjectState
import com.aliothmoon.maafw.runner.*
import com.aliothmoon.maafw.session.SessionIntent
import com.aliothmoon.maafw.session.SessionUiState
import com.aliothmoon.maafw.theme.*
import com.aliothmoon.maafw.ui.components.*
import com.aliothmoon.maafw.ui.logs.logTimeOfDay
import kotlinx.coroutines.delay
import androidx.lifecycle.repeatOnLifecycle

@Composable
internal fun HomeToolbar(
    label: String, busy: Boolean, compact: Boolean, onPreview: () -> Unit, onArchive: () -> Unit,
    onOptions: () -> Unit, onPermissions: () -> Unit, onAbout: () -> Unit,
    lockExecutionId: String? = null,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(if (compact) 48.dp else 60.dp).padding(start = 24.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (MaaTheme.themeStyle == ThemeStyle.REFINED) {
            Icon(painterResource(R.drawable.ic_notification), null, Modifier.size(MaaDesignTokens.IconSize.md),
                tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(MaaDesignTokens.Spacing.sm))
        }
        Text(label, style = ManType.logo, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (lockExecutionId != null) LockedRunAction(lockExecutionId)
        MaaIconButton(if (busy) onPreview else onArchive, Modifier.size(44.dp)) {
            Icon(if (busy) Icons.Outlined.OpenInFull else MaaIcons.History,
                stringResource(if (busy) R.string.preview_game else R.string.log_archive_title),
                Modifier.size(MaaDesignTokens.IconSize.md))
        }
        MaaIconButton(onOptions, Modifier.size(44.dp)) {
            Icon(painterResource(R.drawable.man_sliders), stringResource(R.string.metal_actions), Modifier.size(MaaDesignTokens.IconSize.md))
        }
        Box {
            MaaIconButton({ menu = true }, Modifier.size(44.dp)) {
                Icon(MaaIcons.More, stringResource(R.string.metal_more), Modifier.size(MaaDesignTokens.IconSize.md))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem({ Text(stringResource(R.string.log_archive_title)) }, { menu = false; onArchive() })
                DropdownMenuItem({ Text(stringResource(R.string.permission_section)) }, { menu = false; onPermissions() })
                DropdownMenuItem({ Text(stringResource(R.string.home_app_and_updates)) }, { menu = false; onAbout() })
            }
        }
    }
}

@Composable
private fun LockedRunAction(executionId: String) {
    val context = LocalContext.current
    var confirm by remember(executionId) { mutableStateOf(false) }
    var unavailable by remember(executionId) { mutableStateOf(false) }
    Text(stringResource(R.string.direct_lock_action),
        style = MaterialTheme.typography.labelLarge, maxLines = 1,
        modifier = Modifier.maaClickable { confirm = true }
            .heightIn(min = MaaDesignTokens.RowHeight.touch).wrapContentHeight()
            .padding(horizontal = MaaDesignTokens.Spacing.sm))
    if (confirm || unavailable) {
        val close = { confirm = false; unavailable = false }
        AlertDialog(onDismissRequest = close,
            title = { Text(stringResource(R.string.direct_lock_action)) },
            text = { Text(stringResource(if (unavailable) R.string.direct_lock_failed else R.string.direct_lock_body)) },
            confirmButton = {
                TextButton({
                    if (unavailable) close() else {
                        confirm = false
                        unavailable = !RunForegroundService.lockForRun(context, executionId)
                    }
                }) { Text(stringResource(if (unavailable) android.R.string.ok else R.string.direct_lock_confirm)) }
            },
            dismissButton = {
                if (!unavailable) TextButton(close) { Text(stringResource(android.R.string.cancel)) }
            })
    }
}

@Composable
private fun RunClock(plan: RunPresentation, visible: Boolean) {
    var now by remember(plan.executionId) { mutableLongStateOf(System.nanoTime()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(visible, plan.executionId, plan.endedNs, lifecycle) {
        if (visible && plan.endedNs == null) lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                now = System.nanoTime()
                delay(1000L)
            }
        }
    }
    val sec = ((plan.endedNs ?: now) - plan.startedNs).coerceAtLeast(0L) / 1_000_000_000L
    Text((sec / 60).toString().padStart(2, '0') + ":" + (sec % 60).toString().padStart(2, '0'), style = ManType.numeric)
}

@Composable
private fun HeroFacts(state: SessionUiState, view: RunOverview, visible: Boolean, onPermissions: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val plan = state.runner.presentation
    Row(verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(min = 24.dp)) {
        CompositionLocalProvider(LocalContentColor provides muted) {
            if (view.showingRun) {
                Text(stringResource(if (view.failures > 0) R.string.metal_processed else R.string.metal_done),
                    style = MaterialTheme.typography.bodySmall)
                Text("${view.processed} / ${view.total}", style = ManType.numeric)
                Spacer(Modifier.width(MaaDesignTokens.Spacing.xs))
                if (view.failures > 0) {
                    Text(stringResource(R.string.metal_failed, view.failures), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                } else if (plan != null) {
                    Icon(painterResource(R.drawable.man_timer), stringResource(R.string.metal_elapsed), Modifier.size(MaaDesignTokens.IconSize.sm))
                    RunClock(plan, visible)
                } else Text(state.serviceStatus.text.asString(), style = MaterialTheme.typography.bodySmall)
            } else {
                if (view.total > 0) {
                    Text(stringResource(R.string.tasks_enabled_count, view.total), style = MaterialTheme.typography.bodyMedium)
                    Text("·")
                }
                val ready = state.privilegedServiceConnected && state.canStart
                Text(if (ready) stringResource(R.string.metal_ready) else state.serviceStatus.text.asString(),
                    modifier = Modifier.maaClickable(enabled = !ready, onClick = onPermissions),
                    color = if (state.privilegedServiceConnected) muted else MaaTheme.palette.warning.content,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun RunHero(
    state: SessionUiState, view: RunOverview, onIntent: (SessionIntent) -> Unit, onTasks: () -> Unit,
    onPermissions: () -> Unit, visible: Boolean, wide: Boolean, available: Dp,
) {
    val phase = state.runner.phase
    val busy = phase.isBusy
    val loading = state.projectState is ProjectState.Loading && !busy
    val failed = state.projectState is ProjectState.Error && !busy
    val noTasks = view.total == 0 && !busy
    val small = available < 640.dp || LocalConfiguration.current.screenWidthDp < 355
    val dense = wide && available < 420.dp
    val quiet = !visible || rememberReduceMotion()
    val setup = !busy && !state.privilegedServiceConnected &&
        state.remoteAccess.configuredBackend == RemoteBackend.DIRECT
    val direct by DirectAccess.state.collectAsStateWithLifecycle()
    val recovery by DirectRecovery.state.collectAsStateWithLifecycle()
    val quickStart = setup && recovery.enabled && direct.paired
    val starting = direct.busy || recovery.changing || state.privilegedService == PrivilegedServiceState.Connecting
    var pairingOpen by rememberSaveable(state.remoteAccess.configuredBackend, busy) { mutableStateOf(false) }
    if (pairingOpen && !busy && state.remoteAccess.configuredBackend == RemoteBackend.DIRECT) {
        DirectDialog(direct, state.privilegedService) { pairingOpen = false }
    }
    var queueOpen by remember { mutableStateOf(false) }
    val heading = when {
        phase == RunnerPhase.Stopping -> stringResource(R.string.runner_stopping)
        phase == RunnerPhase.Preparing || loading -> stringResource(R.string.metal_idle)
        phase == RunnerPhase.Running -> view.active?.let { view.labels.getOrNull(it) }
            ?: stringResource(R.string.metal_between)
        failed -> stringResource(R.string.home_status_project_failed)
        view.showingRun -> stringResource(when (state.runner.latestResult) {
            is ExecutionResult.Completed -> R.string.metal_completed
            is ExecutionResult.Cancelled -> R.string.metal_closed
            else -> R.string.metal_ended
        })
        noTasks -> stringResource(R.string.tasks_empty_task_title)
        else -> state.activeConfiguration?.name ?: stringResource(R.string.config_select)
    }.removeSuffix("[安卓实机]").removeSuffix("[安卓真机]").removeSuffix("(beta)")
    val info: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
            val title: @Composable (String) -> Unit = { text ->
                val measure = text.length * LocalDensity.current.fontScale
                val style = when {
                    measure > 8 || (measure > 6 && (small || wide)) -> ManType.small
                    measure > 5 || small || dense -> ManType.compact
                    measure > 4 -> ManType.medium
                    else -> ManType.hero
                }
                Text(text, style = style, textAlign = if (wide) TextAlign.Start else TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.heightIn(min = if (small) 40.dp else 60.dp)
                .maaClickable(enabled = !busy, onClick = onTasks), verticalAlignment = Alignment.CenterVertically) {
                if (quiet) title(heading) else AnimatedContent(heading, transitionSpec = {
                    (fadeIn(tween(ManMotion.fadeMs)) + slideInVertically(tween(ManMotion.fadeMs)) { it / 14 })
                        .togetherWith(fadeOut(tween(MaaMotion.DURATION_SHORT)))
                }, label = "Current task") { title(it) }
                if (!view.showingRun && !noTasks && !loading) {
                    Icon(MaaIcons.ChevronDown, null, Modifier.padding(start = 8.dp).size(MaaDesignTokens.IconSize.sm),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(if (small) 8.dp else 12.dp))
            when {
                loading -> Text(stringResource(R.string.metal_loading), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                quickStart && !failed -> Text(
                    stringResource(if (starting) R.string.direct_connecting else R.string.recovery_home_hint),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                noTasks && !failed && state.privilegedServiceConnected -> Text(stringResource(R.string.tasks_empty_task_hint),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> HeroFacts(state, view, visible, onPermissions)
            }
            EstimateLabel(state.runner, visible, compact = small || wide)
        }
    }
    val actions: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm, Alignment.End)) {
            if (state.catchUp != null && !busy && !setup && !failed && !loading) {
                CatchUpButton(state, onIntent, Modifier.weight(1f))
            } else if (!noTasks || failed) {
                val next = view.next?.takeIf { it.isNotBlank() }
                Row(Modifier.weight(1f).maaClickable(onClick = onTasks).heightIn(min = 44.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (next != null) {
                        Text(stringResource(R.string.metal_next), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Spacer(Modifier.width(MaaDesignTokens.Spacing.sm))
                    }
                    Text(next ?: stringResource(R.string.home_view_tasks), Modifier.weight(1f, false),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(MaaIcons.ChevronRight, null, Modifier.size(MaaDesignTokens.IconSize.sm),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when {
                failed -> MaaOutlinedButton({ onIntent(SessionIntent.ReloadProject) }) { Text(stringResource(R.string.tasks_reload)) }
                setup && !loading -> MaaButton(
                    onClick = {
                        if (quickStart) {
                            DirectAccess.startByUser { result ->
                                if (result.error != null) pairingOpen = true
                            }
                        } else {
                            pairingOpen = true
                            if (DirectAccess.paired) DirectAccess.setup(null, "", null)
                        }
                    },
                    enabled = !starting,
                    modifier = Modifier.widthIn(min = if (small) 96.dp else 108.dp).heightIn(min = 44.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Text(stringResource(when {
                        quickStart -> R.string.recovery_start
                        direct.paired -> R.string.direct_reconnect
                        else -> R.string.direct_entry
                    }), maxLines = 1)
                }
                noTasks && !loading -> MaaOutlinedButton(onTasks) { Text(stringResource(R.string.metal_select)) }
                else -> MaaButton(
                    onClick = { onIntent(if (busy) SessionIntent.Stop else SessionIntent.Start()) },
                    enabled = if (busy) phase != RunnerPhase.Stopping else state.canStart,
                    modifier = Modifier.widthIn(min = if (small) 96.dp else 108.dp).heightIn(min = 44.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Icon(if (busy) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, Modifier.size(MaaDesignTokens.IconSize.md))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (busy) R.string.runner_stop else R.string.runner_start), maxLines = 1)
                }
            }
        }
    }
    val art: @Composable (Modifier) -> Unit = { modifier ->
        if (view.total > 0 && !failed && !loading) {
            val status = stringResource(R.string.metal_status, view.total, view.processed, view.failures)
            StarSequence(view.steps, visible, modifier
                .semantics { contentDescription = status }
                .maaClickable { queueOpen = true }, idle = !view.showingRun)
        } else StarChart(modifier)
    }
    val inset = MaaTheme.style.pagePadding
    if (wide) {
        Row(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(.45f), verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 16.dp)) {
                info()
                actions()
            }
            art(Modifier.weight(.55f).height((available * .51f).coerceIn(132.dp, 340.dp)))
        }
    } else {
        val artHeight = (available * .285f).coerceIn(108.dp, 246.dp)
        Column(Modifier.fillMaxWidth().padding(vertical = if (small) 8.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (small) 8.dp else 16.dp)) {
            Box(Modifier.padding(horizontal = inset)) { info() }
            art(Modifier.fillMaxWidth().height(artHeight))
            Box(Modifier.padding(horizontal = inset)) { actions() }
        }
    }
    if (queueOpen) {
        AlertDialog(onDismissRequest = { queueOpen = false },
            title = { Text(stringResource(R.string.metal_queue), style = MaterialTheme.typography.titleLarge) },
            text = { LazyColumn(Modifier.fillMaxWidth()) {
                itemsIndexed(view.steps) { index, step ->
                    val (text, tint) = when {
                        index == view.cancelled -> R.string.metal_closed to MaterialTheme.colorScheme.onSurfaceVariant
                        step == StepState.Failed -> R.string.metal_failed_item to MaterialTheme.colorScheme.error
                        step == StepState.Active -> R.string.metal_active to MaterialTheme.colorScheme.primary
                        step == StepState.Lit && view.showingRun -> R.string.metal_success to MaaTheme.palette.success.content
                        else -> R.string.metal_queued to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = MaaDesignTokens.RowHeight.compact),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text((index + 1).toString(), style = ManType.time, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(view.labels.getOrNull(index).orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            overflow = TextOverflow.Ellipsis, maxLines = 2)
                        Text(stringResource(text), color = tint, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.background(tint.copy(alpha = .09f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
            } },
            confirmButton = { TextButton({ queueOpen = false; onTasks() }) { Text(stringResource(R.string.home_view_tasks)) } },
            dismissButton = { TextButton({ queueOpen = false }) { Text(stringResource(android.R.string.cancel)) } })
    }
}

@Composable
internal fun HomeJournal(view: RunOverview, logs: () -> RunLogSnapshot, onLogs: () -> Unit,
                         onQueue: () -> Unit, wide: Boolean, compact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val height = if (compact) 28.dp else 36.dp
    val recent = remember(logs, compact, wide) { derivedStateOf { logs().progress.takeLast(if (compact || wide) 3 else 4) } }.value
    Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 4.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 32.dp else 44.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.maaClickable(onClick = onLogs).heightIn(min = if (compact) 32.dp else 44.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.metal_run_log), style = MaterialTheme.typography.titleLarge)
                    Icon(MaaIcons.ChevronRight, null, Modifier.size(MaaDesignTokens.IconSize.sm), tint = colors.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                MaaIconButton(onLogs, Modifier.size(if (compact) 32.dp else 40.dp)) {
                    Icon(Icons.Outlined.OpenInFull, stringResource(R.string.tasks_log),
                        Modifier.size(MaaDesignTokens.IconSize.sm), tint = colors.onSurfaceVariant)
                }
            }
            if (recent.isEmpty()) Text(stringResource(R.string.metal_waiting), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            for (entry in recent) key(entry.id) {
                val error = entry.kind == RunLogKind.Error || entry.kind == RunLogKind.AgentError
                val text = entry.text.asString()
                Row(Modifier.fillMaxWidth().heightIn(min = height), verticalAlignment = Alignment.CenterVertically) {
                    if (error) Box(Modifier.width(2.dp).height(16.dp).background(colors.error))
                    Text(remember(entry.atMillis) { logTimeOfDay(entry.atMillis) }, style = ManType.time, color = MaaTheme.palette.switchOff)
                    Text(remember(text) { if (entry.kind == RunLogKind.Focus) focusPlainText(text) else text },
                        modifier = Modifier.padding(start = 16.dp), style = ManType.log, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (entry === recent.last()) colors.onSurface else colors.onSurfaceVariant)
                }
            }
        }
        if (wide) Column(Modifier.weight(.84f).maaClickable(onClick = onQueue)) {
            val first = view.active?.plus(1) ?: view.processed
            val items = view.labels.subList(first.coerceAtMost(view.labels.size), (first+3).coerceAtMost(view.labels.size))
            Box(Modifier.height(if (compact) 32.dp else 44.dp), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(if (items.isEmpty()) R.string.metal_queue else R.string.metal_next),
                    style = MaterialTheme.typography.titleMedium)
            }
            (items.ifEmpty { view.labels.takeLast(3) }).forEach { label ->
                Box(Modifier.heightIn(min = height), contentAlignment = Alignment.CenterStart) {
                    Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
