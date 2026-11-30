package com.aliothmoon.maafw.remote

import com.aliothmoon.maafw.maa.MaaStatus
import com.aliothmoon.maafw.runner.RunOutcome
import com.aliothmoon.maafw.runner.RuntimeTaskPayload
import org.junit.Assert.*
import org.junit.Test

class GuardedTaskWaiterTest {
    @Test fun `a task that never finishes is aborted at its deadline`() {
        var now = 0L
        var aborts = 0
        val guard = TaskExecutionGuard("stuck", 1000) { now }
        val result = GuardedTaskWaiter.wait(
            { MaaStatus.RUNNING }, { false }, guard::failureReason,
            { aborts++; true }, { now += 200 },
        )
        assertFalse(result.success)
        assertTrue(result.canRecover)
        assertEquals(1, aborts)
        assertEquals(1000, now)
    }

    @Test fun `a non-stoppable task cannot start recovery or later tasks`() {
        var recovered = false
        val executed = mutableListOf<String>()
        val result = TaskSequenceExecutor.run(
            listOf("stuck", "next").map { RuntimeTaskPayload(it, it, emptyList()) }, true, { false },
            execute = {
                executed += it.entry
                GuardedTaskWaiter.wait({ MaaStatus.RUNNING }, { false }, { "超时" }, { false }, { error("must not sleep") })
            },
            recoverToHome = { _, _ -> recovered = true; true },
            onStarted = { _, _ -> }, onFinished = { _, _, _ -> },
        )
        assertEquals(RunOutcome.FAILED, result.outcome)
        assertFalse(recovered)
        assertEquals(listOf("stuck"), executed)
    }

    @Test fun `timeout automatically returns home before the next task`() {
        val calls = mutableListOf<String>()
        val result = TaskSequenceExecutor.run(
            listOf("stuck", "next").map { RuntimeTaskPayload(it, it, emptyList()) }, true, { false },
            execute = {
                calls += it.entry
                if (it.entry == "stuck") GuardedTaskWaiter.wait(
                    { MaaStatus.RUNNING }, { false }, { "超时" }, { calls += "stop"; true }, {},
                ) else TaskAttempt(true, "ok")
            },
            recoverToHome = { _, _ -> calls += "home"; true },
            onStarted = { _, _ -> }, onFinished = { _, _, _ -> },
        )
        assertEquals(RunOutcome.COMPLETED_WITH_FAILURES, result.outcome)
        assertEquals(listOf("stuck", "stop", "home", "next"), calls)
    }

    @Test fun `a manual stop does not trigger automatic error handling`() {
        var polls = 0
        val result = GuardedTaskWaiter.wait(
            { polls++; MaaStatus.RUNNING }, { true }, { "timeout" }, { error("must not recover") }, {},
        )
        assertFalse(result.success)
        assertEquals(0, polls)
    }

    @Test fun `pending then running then completed is successful`() {
        var polls = 0
        var naps = 0
        val statuses = listOf(MaaStatus.PENDING, MaaStatus.RUNNING, MaaStatus.SUCCEEDED)
        val result = GuardedTaskWaiter.wait(
            { statuses[polls++] }, { false }, { null }, { error("must not stop") }, { naps++ },
        )
        assertTrue(result.success)
        assertEquals(2, naps)
    }

    @Test fun `completed work wins over a simultaneous deadline`() {
        val result = GuardedTaskWaiter.wait(
            { MaaStatus.SUCCEEDED }, { false }, { "timeout" }, { error("must not stop completed work") }, {},
        )
        assertTrue(result.success)
    }

    @Test fun `native failures return without an endless wait`() {
        listOf(MaaStatus.FAILED, MaaStatus.INVALID).forEach { status ->
            assertFalse(GuardedTaskWaiter.wait({ status }, { false }, { null }, { error("unexpected abort") }, {}).success)
        }
    }

    @Test fun `work finishing between timeout detection and abort is preserved as success`() {
        var polls = 0
        val result = GuardedTaskWaiter.wait(
            { if (polls++ == 0) MaaStatus.RUNNING else MaaStatus.SUCCEEDED },
            { false }, { "timeout" }, { error("must not abort finished work") }, {},
        )
        assertTrue(result.success)
    }
}
