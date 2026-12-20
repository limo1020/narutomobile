package com.aliothmoon.maafw.ui.home

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.sin
import com.aliothmoon.maafw.domain.ResolvedRunConfiguration
import com.aliothmoon.maafw.runner.*

internal enum class StepState { Lit, Pending, Active, Failed }

internal data class RunOverview(
    val labels: List<String>,
    val steps: List<StepState>,
    val active: Int?,
    val processed: Int,
    val failures: Int,
    val cancelled: Int?,
    val showingRun: Boolean,
) {
    val total get() = steps.size
    val next get() = active?.let { labels.getOrNull(it + 1) }
}

internal fun overviewOf(runner: RunnerState, configuration: ResolvedRunConfiguration?, lastRun: Boolean): RunOverview {
    val live = runner.activeExecution
    val plan = runner.presentation
    val showingRun = runner.phase.isBusy || (lastRun && runner.latestResult != null &&
        plan != null && plan.configurationId == configuration?.id)
    if (!showingRun) {
        val enabled = configuration?.tasks.orEmpty().filter { it.effectiveEnabled }.map { it.label }
        return RunOverview(enabled, List(enabled.size) { StepState.Lit }, null, 0, 0, null, false)
    }
    val results = live?.taskResults ?: runner.latestResult?.taskResults.orEmpty()
    val count = live?.totalTaskCount ?: plan?.labels?.size ?: results.size
    val cancelled = plan?.cancelledIndex?.takeIf { it in results.indices }
    val processed = (results.size - if (cancelled != null) 1 else 0).coerceIn(0, count)
    val active = if (runner.phase != RunnerPhase.Running || live == null) null else {
        val index = if (plan == null && live.currentTaskName != null) live.completedTaskCount else plan?.activeIndex
        index?.takeIf { it in results.size until count }
    }
    val steps = List(count) { index ->
        when {
            index == active -> StepState.Active
            index == cancelled || index !in results.indices -> StepState.Pending
            results[index].success -> StepState.Lit
            else -> StepState.Failed
        }
    }
    val labels = plan?.labels ?: List(count) { i ->
        if (i == active) live?.currentTaskLabel.orEmpty() else results.getOrNull(i)?.taskName.orEmpty()
    }
    return RunOverview(labels, steps, active, processed, steps.count { it == StepState.Failed }, cancelled, true)
}

// Coordinates in the 390 × 195 artboard. Keep the order of instances, including repeated names.
// Long plans wrap into alternating rows so consecutive tasks stay adjacent.
internal fun orbitPoint(index: Int, count: Int): Offset {
    val rows = (count + 47) / 48
    val columns = (count + rows - 1) / rows
    val row = index / columns
    val fraction = if (count == 1) .5f else (index % columns).toFloat() / (columns - 1)
    val t = if (row % 2 == 0) fraction else 1f - fraction
    val y = if (rows == 1) 147f - 67f * t - sin(2.4 * PI * t - .5).toFloat() * 15f
        else 105f + 63f * row / (rows - 1) - sin(2 * PI * t).toFloat() * 8f
    return Offset(19f + 352f * t, y)
}
