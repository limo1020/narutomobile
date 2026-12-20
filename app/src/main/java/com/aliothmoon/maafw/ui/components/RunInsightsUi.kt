package com.aliothmoon.maafw.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.domain.RunMode
import com.aliothmoon.maafw.runner.*
import com.aliothmoon.maafw.session.SessionIntent
import com.aliothmoon.maafw.session.SessionUiState
import com.aliothmoon.maafw.session.TaskSurface
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.theme.MaaIcons
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
internal fun CatchUpButton(
    state: SessionUiState, onIntent: (SessionIntent) -> Unit, modifier: Modifier = Modifier, outlined: Boolean = false,
) {
    val offer = state.catchUp ?: return
    var open by remember(offer) { mutableStateOf(false) }
    val label = stringResource(R.string.catch_up_action, offer.items.size)
    if (outlined) {
        MaaOutlinedButton({ open = true }, modifier.heightIn(min = 48.dp), enabled = state.canStart,
            contentPadding = PaddingValues(horizontal = MaaDesignTokens.Spacing.sm)) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    } else {
        Row(modifier.maaClickable(enabled = state.canStart) { open = true }.heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(MaaIcons.ChevronRight, null, Modifier.size(MaaDesignTokens.IconSize.sm),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) MaaModalSheet({ open = false }) { body ->
        CatchUpReview(state, offer, TaskSurface.InApp, onIntent, { open = false }, body)
    }
}

/** Overlay hosts this inline, without opening a second Android window over the game. */
@Composable
internal fun CatchUpReview(
    state: SessionUiState, offer: CatchUpOffer, surface: TaskSurface, onIntent: (SessionIntent) -> Unit,
    close: () -> Unit, modifier: Modifier,
) {
    val blocked = state.runMode == RunMode.FOREGROUND && surface == TaskSurface.InApp
    var checks by remember(offer) { mutableStateOf(offer.items.filter { it.reason == Remainder.NotStarted }.map { it.id }.toSet()) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        MaaSheetHeader(stringResource(R.string.catch_up_title), close)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item {
                Text(stringResource(if (blocked) R.string.catch_up_preview else R.string.catch_up_hint),
                    style = MaterialTheme.typography.bodyMedium, color = muted,
                    modifier = Modifier.padding(vertical = MaaDesignTokens.Spacing.md))
            }
            items(offer.items, key = { it.id }) { item ->
                val selected = item.id in checks
                val status = when (item.reason) {
                    Remainder.NotStarted -> R.string.catch_up_pending
                    Remainder.Failed -> R.string.catch_up_failed
                    Remainder.Interrupted -> R.string.catch_up_interrupted
                    Remainder.Unconfirmed -> R.string.catch_up_unknown
                }
                HorizontalDivider(thickness = MaaDesignTokens.Separator.thickness, color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(selected, role = Role.Checkbox, enabled = !blocked) {
                        checks = if (it) checks + item.id else checks - item.id
                    }, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm)) {
                    if (!blocked) MaaCheckbox(selected, null)
                    Text(item.label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(status), style = MaterialTheme.typography.bodySmall,
                        color = if (item.reason == Remainder.NotStarted) muted else MaaTheme.palette.warning.content)
                }
            }
            if (!blocked) item {
                Text(stringResource(R.string.catch_up_footer), color = muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = MaaDesignTokens.Spacing.md))
            }
        }
        if (!blocked) MaaButton(
            onClick = {
                close()
                onIntent(SessionIntent.Start(surface = surface, catchUp = offer.request(checks)))
            },
            enabled = checks.isNotEmpty() && state.canStart,
            modifier = Modifier.fillMaxWidth().padding(vertical = MaaDesignTokens.Spacing.sm).heightIn(min = 44.dp),
        ) {
            Text(if (checks.isEmpty()) stringResource(R.string.catch_up_choose) else stringResource(R.string.catch_up_run, checks.size))
        }
    }
}

private val finishTime = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun EstimateLabel(runner: RunnerState, visible: Boolean = true, compact: Boolean = false) {
    val plan = runner.presentation ?: return
    if (!visible || runner.phase != RunnerPhase.Running || plan.activeIndex == null || plan.typicalMs.isEmpty()) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var left by remember(plan) { mutableStateOf(plan.remaining(System.nanoTime())) }
    if (left != null) LaunchedEffect(plan, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val value = plan.remaining(System.nanoTime()) ?: break
                left = value
                if (value.millis <= 1_000L) break
                delay(value.millis % 60_000L + 1_000L)
            }
        }
    }
    val estimate = left
    val text = if (estimate == null) stringResource(R.string.estimate_learn) else {
        val minutes = (estimate.millis + 59_999) / 60_000
        val span = when {
            estimate.millis < 60_000 -> stringResource(R.string.estimate_under_minute)
            minutes < 60 -> stringResource(R.string.estimate_minutes, minutes)
            else -> stringResource(R.string.estimate_hours, minutes / 60, minutes % 60)
        }
        val duration = stringResource(if (estimate.approximate) R.string.estimate_rough else R.string.estimate_remaining, span)
        if (estimate.millis <= 1000 && estimate.approximate) stringResource(R.string.estimate_over)
        else if (compact || estimate.millis < 60_000L) duration
        else {
            val end = remember(estimate) { LocalTime.now().plusSeconds(estimate.millis / 1000).format(finishTime) }
            stringResource(R.string.estimate_clock, duration, stringResource(R.string.estimate_finish, end))
        }
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}
