package com.aliothmoon.maafw.ui.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.i18n.asString
import com.aliothmoon.maafw.runner.ExecutionResult
import com.aliothmoon.maafw.runner.RunnerPhase
import com.aliothmoon.maafw.runner.RunnerState
import com.aliothmoon.maafw.runner.isBusy
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.theme.ThemeStyle

/** 只读本轮的真实执行结果；不从日志文字猜测成功，也不随每行日志刷新。 */
@Composable
internal fun RunStatusCard(runner: RunnerState, onShowProblems: () -> Unit, problemsLabel: Int = R.string.run_status_view_problems) {
    val busy = runner.phase.isBusy
    val execution = runner.activeExecution
    val result = runner.latestResult
    if (!busy && result == null) return
    val failures = result?.taskResults?.count { !it.success } ?: 0
    val succeeded = result?.taskResults?.count { it.success } ?: 0
    val completed = !busy && result is ExecutionResult.Completed && failures == 0
    val hasProblems = !busy && result !is ExecutionResult.Cancelled &&
        (failures > 0 || result is ExecutionResult.Failed || result is ExecutionResult.CompletedWithFailures)
    val colors = MaterialTheme.colorScheme
    val refined = MaaTheme.themeStyle == ThemeStyle.REFINED
    val accent = when {
        hasProblems -> colors.error
        completed -> MaaTheme.palette.success.content
        else -> colors.primary
    }
    Surface(
        color = if (refined) colors.background else colors.surface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(if (refined) 0.dp else 14.dp),
        border = if (refined) null else BorderStroke(0.5.dp, colors.onSurface.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = if (refined) 0.dp else 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(when (runner.phase) {
                                RunnerPhase.Preparing -> R.string.run_status_preparing
                                RunnerPhase.Stopping -> R.string.runner_stopping
                                else -> R.string.run_status_running
                            }),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            execution?.currentTaskLabel ?: stringResource(R.string.run_status_waiting),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (execution != null && execution.totalTaskCount > 0) {
                        Text(
                            "${execution.completedTaskCount} / ${execution.totalTaskCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (refined) colors.onSurface else colors.primary,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
                com.aliothmoon.maafw.ui.components.EstimateLabel(runner, compact = true)
                // Each segment is an actual queue item. Collapse very long queues to a single bar.
                val total = execution?.totalTaskCount ?: 0
                val results = execution?.taskResults.orEmpty()
                val done = if (total > 0) (results.size.toFloat() / total).coerceIn(0f, 1f) else 0f
                val track = colors.onSurface.copy(alpha = 0.12f)
                Canvas(Modifier.fillMaxWidth().height(5.dp).semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(done, 0f..1f)
                }) {
                    if (total <= 0 || total > size.width / 6.dp.toPx()) {
                        drawRect(track)
                        drawRect(colors.primary, size = Size(size.width * done, size.height))
                    } else {
                        val gap = 2.dp.toPx()
                        val step = (size.width + gap) / total
                        repeat(total) { i ->
                            val tone = when (results.getOrNull(i)?.success) {
                                true -> colors.primary
                                false -> colors.error
                                null -> if (i == results.size) colors.primary.copy(alpha = 0.40f) else track
                            }
                            drawRect(tone, Offset(i * step, 0f), Size(step - gap, size.height))
                        }
                    }
                }
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stackAction = maxWidth < 345.dp * LocalDensity.current.fontScale
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = when {
                                    completed -> Icons.Outlined.CheckCircle
                                    hasProblems -> Icons.Outlined.ErrorOutline
                                    else -> Icons.Outlined.PauseCircleOutline
                                },
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    stringResource(when {
                                        completed -> R.string.run_status_complete
                                        hasProblems -> R.string.run_status_attention
                                        else -> R.string.run_status_stopped
                                    }),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    when (result) {
                                        is ExecutionResult.Failed -> result.reason.asString()
                                        is ExecutionResult.Cancelled -> stringResource(R.string.run_status_cancelled_count, succeeded)
                                        else -> stringResource(R.string.run_status_counts, succeeded, failures)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (hasProblems && !stackAction) TextButton(onClick = onShowProblems) {
                                Text(stringResource(problemsLabel), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (hasProblems && stackAction) TextButton(
                            onClick = onShowProblems,
                            modifier = Modifier.padding(start = 22.dp),
                        ) {
                            Text(stringResource(problemsLabel), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}
