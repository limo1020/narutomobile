package com.aliothmoon.maafw.ui.tasks

import com.aliothmoon.maafw.theme.ThemeStyle
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.ui.components.ChapterHeader
import com.aliothmoon.maafw.ui.components.maaClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.domain.ResolvedConfiguredTask
import com.aliothmoon.maafw.domain.ResolvedRunConfiguration
import com.aliothmoon.maafw.domain.uniqueCopyLabel
import com.aliothmoon.maafw.session.SessionIntent
import com.aliothmoon.maafw.runner.RunResumePoint
import androidx.compose.ui.unit.dp
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.theme.MaaIcons
import com.aliothmoon.maafw.theme.OpaqueTheme
import com.aliothmoon.maafw.ui.components.MaaEmptyState
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** 任务列表与它的拖拽序；空列表时只显示空状态（添加入口在配置选择行） */
@Composable
internal fun TaskList(
    active: ResolvedRunConfiguration,
    locked: Boolean,
    canStart: Boolean,
    onIntent: (SessionIntent) -> Unit,
    onRequestAddTasks: () -> Unit,
    onEditTask: (String) -> Unit,
    modifier: Modifier = Modifier,
    currentId: String? = null,
) {
    val copySuffix = stringResource(R.string.tasks_copy_suffix)
    var renamingTask by remember { mutableStateOf<ResolvedConfiguredTask?>(null) }
    var arranging by remember(active.id) { mutableStateOf(false) }

    if (active.tasks.isEmpty()) {
        MaaEmptyState(
            icon = Icons.Outlined.AddTask,
            title = stringResource(R.string.tasks_empty_task_title),
            hint = stringResource(R.string.tasks_empty_task_hint),
            modifier = modifier,
            action = {
                FilledTonalButton(onClick = onRequestAddTasks, enabled = !locked) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(MaaDesignTokens.IconSize.sm),
                    )
                    Spacer(Modifier.width(MaaDesignTokens.Spacing.xs))
                    Text(stringResource(R.string.tasks_add_task))
                }
            },
        )
        return
    }

    // 拖拽用本地顺序，松手发 MoveTask；DataStore 回流后以权威顺序为准
    val canonicalIds = remember(active.tasks) { active.tasks.map { it.instanceId } }
    val canonicalState = rememberUpdatedState(canonicalIds)
    var pendingOrder by remember(active.id) { mutableStateOf<List<String>?>(null) }

    fun currentOrder(): List<String> {
        val canonical = canonicalState.value
        val pending = pendingOrder
        return if (pending != null && pending.toSet() == canonical.toSet()) pending else canonical
    }

    val listState = rememberLazyListState()
    val reorderableState = rememberReorderableLazyListState(listState) { from, to ->
        pendingOrder = currentOrder().toMutableList().apply {
            add(to.index, removeAt(from.index))
        }
    }
    val tasksById = remember(active.tasks) { active.tasks.associateBy { it.instanceId } }

    val sky = MaaTheme.themeStyle == ThemeStyle.REFINED
    val order = currentOrder()
    val canStartHere = canStart && !arranging && order == canonicalIds
    Column(if (sky) modifier else modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface)) {
        if (arranging && !locked) Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.tasks_arranging), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { arranging = false }) { Text(stringResource(R.string.common_done)) }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            contentPadding = PaddingValues(bottom = MaaDesignTokens.Spacing.sm),
        ) {
            items(
                items = order,
                key = { it },
                contentType = { "task" },
            ) { instanceId ->
                val task = tasksById[instanceId] ?: return@items
                ReorderableItem(reorderableState, key = instanceId) { isDragging ->
                    TaskRow(
                        task = task,
                        running = currentId == instanceId,
                        arranging = arranging && !locked,
                        onArrange = { arranging = true },
                        locked = locked,
                        isDragging = isDragging,
                        dragHandleModifier = Modifier.draggableHandle(
                            enabled = arranging && !locked,
                            onDragStopped = {
                                val target = currentOrder().indexOf(instanceId)
                                val origin = canonicalState.value.indexOf(instanceId)
                                if (target >= 0 && origin >= 0 && target != origin) {
                                    onIntent(SessionIntent.MoveTask(active.id, instanceId, target))
                                }
                            },
                        ),
                        onToggle = { enabled ->
                            onIntent(SessionIntent.ToggleTask(active.id, task.instanceId, enabled))
                        },
                        onRemove = {
                            onIntent(SessionIntent.RemoveTask(active.id, task.instanceId))
                        },
                        onDuplicate = {
                            val copyName = uniqueCopyLabel(task.label, copySuffix, active.tasks.map { it.label })
                            onIntent(SessionIntent.DuplicateTask(active.id, task.instanceId, copyName))
                        },
                        onRename = { renamingTask = task },
                        onClick = {
                            if (task.hasOptions) onEditTask(task.instanceId)
                        },
                        canStart = canStartHere,
                        onStartFromHere = {
                            onIntent(SessionIntent.Start(startFromTask = RunResumePoint(
                                active.id, task.instanceId, task.taskName, task.label,
                            )))
                        },
                        // Let the reorder library track displaced lazy items only while dragging.
                        modifier = if (arranging) Modifier.animateItem() else Modifier,
                    )
                }
                if (!sky && instanceId != order.lastOrNull()) HorizontalDivider(
                    modifier = Modifier.padding(start = 52.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
    renamingTask?.let { task ->
        var name by remember(task.instanceId) {
            mutableStateOf(TextFieldValue(task.label, TextRange(0, task.label.length)))
        }
        OpaqueTheme {
            AlertDialog(
                onDismissRequest = { renamingTask = null },
                title = { Text(stringResource(R.string.tasks_rename_dialog_title)) },
                text = {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.tasks_rename_label)) },
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        onIntent(SessionIntent.RenameTask(active.id, task.instanceId, name.text.trim()))
                        renamingTask = null
                    }) { Text(stringResource(R.string.common_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { renamingTask = null }) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                },
            )
        }
    }
}

/** 标题占用剩余空间，新增和日志入口保持可点。 */
@Composable
internal fun ConfigurationSelectorRow(
    active: ResolvedRunConfiguration?,
    locked: Boolean,
    logOpen: Boolean,
    onSelectConfig: () -> Unit,
    onAddTasks: () -> Unit,
    onToggleLog: () -> Unit,
    modifier: Modifier = Modifier,
    showLogToggle: Boolean = true,
) {
    val window = LocalConfiguration.current
    val roomy = MaaTheme.themeStyle == ThemeStyle.REFINED &&
        window.screenHeightDp >= 690 && LocalDensity.current.fontScale <= 1.25f
    val tools: @Composable () -> Unit = {
        if (showLogToggle) TextButton(onClick = onToggleLog, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text(stringResource(if (logOpen) R.string.tasks_list else R.string.tasks_log), maxLines = 1)
        }
        if (!locked) IconButton(onClick = onAddTasks, enabled = active != null) {
            Icon(MaaIcons.Add, stringResource(R.string.tasks_add_task), modifier = Modifier.size(MaaDesignTokens.IconSize.md))
        }
    }
    if (roomy) ChapterHeader(if (logOpen) R.string.metal_run_log else R.string.nav_tasks) { tools() }
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        val count = remember(active?.tasks) { active?.tasks?.count { it.effectiveEnabled } ?: 0 }
        val title = active?.name ?: stringResource(R.string.config_select)
        val label = stringResource(R.string.tasks_enabled_count, count)
        Row(Modifier.weight(1f).clip(MaterialTheme.shapes.small).maaClickable(enabled = !locked, onClick = onSelectConfig)
            .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, false)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = if (roomy) 1 else 2,
                    overflow = TextOverflow.Ellipsis)
                if (!roomy) Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!locked) Icon(Icons.Outlined.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(MaaDesignTokens.IconSize.md))
        }
        if (roomy) Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else tools()
    }
}
