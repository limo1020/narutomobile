package com.aliothmoon.maafw.remote

import com.aliothmoon.maafw.runner.RunOutcome
import com.aliothmoon.maafw.runner.RuntimeTaskPayload

internal data class TaskAttempt(
    val success: Boolean,
    val message: String,
    val canRecover: Boolean = true,
    val completedBeforeReturnFailure: Boolean = false,
)

internal data class TaskSequenceResult(val outcome: Int, val reason: String = "")

/** One task is posted at a time. Recovery never restarts the failed task or consumes the next task. */
internal object TaskSequenceExecutor {
    fun run(
        tasks: List<RuntimeTaskPayload>,
        recoverAfterFailure: Boolean,
        isUserStopped: () -> Boolean,
        execute: (RuntimeTaskPayload) -> TaskAttempt,
        recoverToHome: (RuntimeTaskPayload, RuntimeTaskPayload?) -> Boolean,
        onStarted: (RuntimeTaskPayload, Int) -> Unit,
        onFinished: (RuntimeTaskPayload, TaskAttempt, Boolean) -> Unit,
        prepareBeforeTasks: () -> Boolean = { true },
        completeAfterReturn: (RuntimeTaskPayload, RuntimeTaskPayload?) -> Boolean = recoverToHome,
    ): TaskSequenceResult {
        if (isUserStopped()) return TaskSequenceResult(RunOutcome.CANCELLED)
        val ready = prepareBeforeTasks()
        if (isUserStopped()) return TaskSequenceResult(RunOutcome.CANCELLED)
        if (!ready) return TaskSequenceResult(
            RunOutcome.FAILED,
            "启动前未能确认游戏主页，所选任务及后续任务均未执行",
        )
        var anyFailed = false
        tasks.forEachIndexed { index, task ->
            if (isUserStopped()) return TaskSequenceResult(RunOutcome.CANCELLED)
            onStarted(task, index)
            val result = execute(task)
            val stopped = isUserStopped()
            // Completed content with an unsuccessful exit is distinct from failed content.
            // Finish it only after an independent home verification; never rerun its rewards.
            if (!result.success && !stopped && result.canRecover &&
                result.completedBeforeReturnFailure && recoverAfterFailure
            ) {
                val home = completeAfterReturn(task, tasks.getOrNull(index + 1))
                val cancelled = isUserStopped()
                val finished = if (home && !cancelled) result.copy(
                    success = true, message = "结算已确认，返回游戏主页已确认",
                ) else result
                onFinished(task, finished, cancelled)
                if (cancelled) return TaskSequenceResult(RunOutcome.CANCELLED)
                if (!home) return TaskSequenceResult(RunOutcome.FAILED,
                    "任务内容已结算，但未能确认回到游戏主页，已停止后续任务")
                return@forEachIndexed
            }
            onFinished(task, result, !result.success && stopped)
            if (stopped) return TaskSequenceResult(RunOutcome.CANCELLED)
            if (!result.success) {
                anyFailed = true
                if (!result.canRecover) return TaskSequenceResult(RunOutcome.FAILED, result.message)
                if (!recoverAfterFailure) return TaskSequenceResult(RunOutcome.COMPLETED_WITH_FAILURES)
                val recovered = recoverToHome(task, tasks.getOrNull(index + 1))
                if (isUserStopped()) return TaskSequenceResult(RunOutcome.CANCELLED)
                if (!recovered) return TaskSequenceResult(
                    RunOutcome.FAILED,
                    "未能确认返回游戏主页，已停止后续任务",
                )
            }
        }
        return TaskSequenceResult(if (anyFailed) RunOutcome.COMPLETED_WITH_FAILURES else RunOutcome.COMPLETED)
    }
}
