package com.aliothmoon.maafw.remote

import com.aliothmoon.maafw.maa.MaaStatus

/** Native Wait has no task deadline. Polling keeps every configured task under the same guard. */
internal object GuardedTaskWaiter {
    fun wait(
        status: () -> Int,
        isUserStopped: () -> Boolean,
        failureReason: () -> String?,
        abort: (String) -> Boolean,
        sleep: () -> Unit,
    ): TaskAttempt {
        while (true) {
            if (isUserStopped()) return TaskAttempt(false, "任务已手动停止")
            val current = status()
            if (current != MaaStatus.PENDING && current != MaaStatus.RUNNING) {
                return TaskAttempt(current == MaaStatus.SUCCEEDED, "status=$current")
            }
            val reason = failureReason()
            if (reason != null) {
                val latest = status()
                if (latest != MaaStatus.PENDING && latest != MaaStatus.RUNNING) {
                    return TaskAttempt(latest == MaaStatus.SUCCEEDED, "status=$latest")
                }
                val stopped = abort(reason)
                return TaskAttempt(false, if (stopped) reason else "$reason；底层执行未能停止，已结束本轮，请重新加载服务", stopped)
            }
            sleep()
        }
    }
}
