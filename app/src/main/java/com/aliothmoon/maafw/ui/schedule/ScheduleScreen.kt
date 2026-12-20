package com.aliothmoon.maafw.ui.schedule

import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.Canvas
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.aliothmoon.maafw.theme.ManType
import com.aliothmoon.maafw.theme.ThemeStyle
import com.aliothmoon.maafw.ui.components.ChapterHeader
import com.aliothmoon.maafw.ui.components.SectionLabel
import com.aliothmoon.maafw.ui.home.drawSpark
import java.time.Instant
import java.time.ZoneId
import androidx.compose.ui.unit.dp
import com.aliothmoon.maafw.ui.components.MaaButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import com.aliothmoon.maafw.schedule.ScheduleType
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.schedule.ScheduleHealthIssue
import com.aliothmoon.maafw.schedule.ScheduleIntent
import com.aliothmoon.maafw.schedule.ScheduleRow
import com.aliothmoon.maafw.schedule.ScheduleUiState
import com.aliothmoon.maafw.i18n.asString
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.theme.MaaTone
import com.aliothmoon.maafw.ui.components.MaaSwitch
import com.aliothmoon.maafw.ui.components.MaaToneBadge
import com.aliothmoon.maafw.ui.components.maaClickable

/**
 * 定时 tab：规则列表 + 触发日志入口
 *
 * 编辑与日志都走 sheet，不再开一层全屏——这两块内容都不满一屏，全屏只会多一次进出动画
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    state: ScheduleUiState,
    onIntent: (ScheduleIntent) -> Unit,
    onEdit: (String?) -> Unit,
    onOpenLog: () -> Unit,
    onFixIssue: (ScheduleHealthIssue) -> Unit,
    onOpenWakeUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ScheduleSetupWizard(
        pending = state.setupWizard,
        backend = state.backend,
        onFix = onFixIssue,
        onDismiss = { onIntent(ScheduleIntent.DismissSetupWizard) },
    )
    state.autoStartPrompt?.let { target ->
        ScheduleAutoStartPrompt(
            target = target,
            onDismiss = { never -> onIntent(ScheduleIntent.DismissAutoStartPrompt(never)) },
        )
    }
    // 编辑与日志都进二级页面（NavHost 推入），草稿与日志快照归各自的页面管
    Column(modifier = modifier.fillMaxSize()) {
        ChapterHeader(R.string.nav_schedule, Modifier.padding(horizontal = MaaTheme.style.pagePadding)) {
            // 与健康卡上「系统未允许精确闹钟」那一项同一条路；那一项只在被关掉时出现，
            // 允许之后就没别的地方能回到系统开关页了
            if (state.exactAlarmConfigurable) {
                IconButton(
                    onClick = { onIntent(ScheduleIntent.RequestExactAlarmPermission) },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = stringResource(
                            R.string.schedule_exact_alarm_settings,
                        ),
                    )
                }
            }
            // 解锁方式只对定时生效，放这里而不是设置页（对齐 MaaMeow）
            IconButton(onClick = onOpenWakeUnlock) {
                Icon(
                    imageVector = Icons.Outlined.LockOpen,
                    contentDescription = stringResource(R.string.schedule_wake_unlock_title),
                )
            }
            IconButton(onClick = onOpenLog) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = stringResource(R.string.schedule_log_title),
                )
            }
        }
        val sky = MaaTheme.themeStyle == ThemeStyle.REFINED
        val next = remember(state.rows) {
            state.rows.asSequence().filter { it.strategy.enabled && !it.configurationMissing }
                .mapNotNull { it.nextTriggerAt }.minOrNull()
        }
        val empty = state.rows.isEmpty() && state.healthIssues.isEmpty()
        if (empty) {
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                ScheduleEmptyState()
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    top = 14.dp,
                    start = MaaTheme.style.pagePadding,
                    end = MaaTheme.style.pagePadding,
                    bottom = MaaDesignTokens.Spacing.lg,
                ),
                verticalArrangement = Arrangement.spacedBy(MaaTheme.style.sectionSpacing),
            ) {
                // 有没有规则都进列表：五六项加厂商提示在矮屏 / 横屏上超出一屏，放列表外就被截掉
                if (state.healthIssues.isNotEmpty()) {
                    item(key = "health") {
                        ScheduleHealthCard(
                            issues = state.healthIssues,
                            backend = state.backend,
                            onFix = onFixIssue,
                        )
                    }
                }
                if (sky && next != null) item(key = "next-alarm") {
                    NextAlarm(next)
                }
                if (state.rows.isNotEmpty()) {
                    if (sky) item(key = "rule-heading") { SectionLabel(stringResource(R.string.observatory_rules)) }
                    items(state.rows, key = { it.strategy.id }) { row ->
                        ScheduleRowCard(
                            row = row,
                            onClick = { onEdit(row.strategy.id) },
                            onToggle = { onIntent(ScheduleIntent.SetEnabled(row.strategy.id, it)) },
                        )
                    }
                }
            }
        }
        MaaButton(
            onClick = { onEdit(null) },
            modifier = Modifier.padding(horizontal = MaaTheme.style.pagePadding, vertical = 10.dp)
                .fillMaxWidth().height(50.dp),
        ) {
            Icon(Icons.Outlined.Add, null, Modifier.size(20.dp))
            Text(stringResource(R.string.schedule_add), Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun ScheduleRowCard(
    row: ScheduleRow,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val strategy = row.strategy
    val sky = MaaTheme.themeStyle == ThemeStyle.REFINED
    androidx.compose.material3.Surface(
        shape = MaterialTheme.shapes.medium,
        border = if (sky) null else androidx.compose.foundation.BorderStroke(MaaDesignTokens.Separator.thickness, MaterialTheme.colorScheme.outlineVariant),
        color = if (sky) Color.Transparent else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .maaClickable(shape = MaterialTheme.shapes.medium, onClick = onClick),
    ) {
        Row(
            modifier = if (sky) Modifier.padding(vertical = 4.dp) else Modifier.padding(MaaDesignTokens.Card.innerPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md),
        ) {
            val fixed = strategy.scheduleType == ScheduleType.FIXED_TIME && strategy.executionTimes.isNotEmpty()
            val times = if (fixed) strategy.executionTimes.joinToString("   ") { it.format(TIME_ONLY) }
                else strategy.asUiText().asString()
            val compact = sky && fixed && strategy.executionTimes.size == 1 &&
                LocalConfiguration.current.screenWidthDp >= 350 && LocalDensity.current.fontScale <= 1.15f
            val time: @Composable () -> Unit = {
                Text(times, style = if (fixed) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                    color = if (strategy.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (compact) time()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!compact) time()
                Text(
                    strategy.name.ifBlank { stringResource(R.string.schedule_edit_name_placeholder) },
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (fixed) Text(
                    if (strategy.daysOfWeek.size == 7) stringResource(R.string.schedule_edit_every_day)
                    else java.time.DayOfWeek.entries.filter { it in strategy.daysOfWeek }.joinToString(" ") { it.shortLabel() },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NextTriggerLine(row)
            }
            MaaSwitch(checked = strategy.enabled, onCheckedChange = onToggle)
        }
    }
}

@Composable
private fun NextTriggerLine(row: ScheduleRow) {
    when {
        // 排在停用之前：配置没了是要用户动手的状态，比「已停用」更该先看见
        row.configurationMissing -> MaaToneBadge(
            text = stringResource(R.string.schedule_configuration_missing),
            // 与任务行的「不适用」同款：MaaPalette 没有 error 档，就地取 colorScheme
            tone = MaaTone(
                MaterialTheme.colorScheme.error,
                MaterialTheme.colorScheme.errorContainer,
            ),
        )

        !row.strategy.enabled -> MaaToneBadge(
            text = stringResource(R.string.schedule_disabled),
            tone = MaaTheme.palette.neutral,
        )

        row.nextTriggerAt == null -> MaaToneBadge(
            text = stringResource(R.string.schedule_next_none),
            tone = MaaTheme.palette.warning,
        )

        else -> Text(
            text = stringResource(R.string.schedule_next_trigger, formatTriggerTime(row.nextTriggerAt)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScheduleEmptyState() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.man_clock), null,
            modifier = Modifier.size(MaaDesignTokens.IconSize.xl),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(MaaDesignTokens.Spacing.xl))
        Text(stringResource(R.string.schedule_empty), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.schedule_empty_hint), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Render only the time supplied by the scheduler. Never recalculate a rule in the UI. */
@Composable
private fun NextAlarm(next: Long) {
    val local = Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault())
    val day = local.toLocalDate().toString().takeLast(5).replace('-', '/')
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.observatory_next), style = ManType.tab, color = colors.onSurfaceVariant)
        val timeStyle = if (LocalDensity.current.fontScale > 1.2f) ManType.hero else ManType.alarm
        val dateStyle = MaterialTheme.typography.bodySmall.toSpanStyle().copy(color = colors.onSurfaceVariant)
        Text(buildAnnotatedString {
            append(local.format(TIME_ONLY))
            withStyle(dateStyle) { append("　  " + day) }
        }, style = timeStyle)
        Canvas(Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 8.dp)) {
            drawLine(colors.outline, Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
            repeat(9) { i -> drawCircle(colors.outline, (if (i % 2 == 0) 2.5.dp else 1.5.dp).toPx(),
                Offset(size.width * i / 8f, center.y)) }
            drawSpark(Offset(size.width * local.toLocalTime().toSecondOfDay() / 86400f, center.y), colors.primary, 1.1.dp.toPx())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(5) { i -> Text((i * 6).toString(), style = ManType.time, color = colors.onSurfaceVariant) }
        }
        HorizontalDivider(Modifier.padding(top = 24.dp), thickness = MaaDesignTokens.Separator.thickness, color = colors.outlineVariant)
    }
}
