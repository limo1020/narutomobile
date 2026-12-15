package com.aliothmoon.maafw.runner

import com.aliothmoon.maafw.domain.ControllerDefinition
import com.aliothmoon.maafw.domain.ResourceDefinition
import com.aliothmoon.maafw.domain.RunConfigurationId
import com.aliothmoon.maafw.domain.RunMode
import com.aliothmoon.maafw.i18n.UiText
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ThermalGuardTest {

    private val plan = RunPlan(
        projectName = "demo",
        projectVersion = "1",
        controller = ControllerDefinition(),
        resource = ResourceDefinition("官服", listOf("./base")),
        runConfigurationId = RunConfigurationId("c1"),
        tasks = emptyList(),
    )

    private class RecordingRunJournal : RunJournal {
        val notes = mutableListOf<Pair<RunNote, UiText>>()

        override suspend fun begin(plan: RunPlan, executionId: String) = Unit

        override suspend fun end(executionId: String, reason: RunEndReason) = Unit

        override fun note(executionId: String, level: RunNote, text: UiText) {
            notes += level to text
        }
    }

    private val journal = RecordingRunJournal()
    private val ctx = RunContext(RunTrigger.Manual, RunMode.BACKGROUND, plan, journal = journal)

    /** 把 runner 置成正在跑 [executionId] 那一轮 */
    private fun runnerRunning(executionId: String = ctx.executionId) = RecordingEventRunnerPort().apply {
        setState(
            RunnerState(
                phase = RunnerPhase.Running,
                activeExecution = ActiveExecution(
                    executionId = executionId,
                    runConfigurationId = plan.runConfigurationId,
                    currentTaskName = null,
                    completedTaskCount = 0,
                    totalTaskCount = 0,
                    taskResults = emptyList(),
                ),
            ),
        )
    }

    @Test
    fun allStatusesBlockAndStopOnlyAtSevereOrAbove() = runTest {
        for (n in 0..6) {
            val runner = runnerRunning()
            val guard = ThermalGuard(runner, backgroundScope, { n }, flowOf(n, n))
            assertEquals(n >= 3, guard.evaluate(ctx) is Verdict.Block)
            val link = guard.engage(ctx) as EngageResult.Engaged
            runCurrent()
            assertEquals(if (n >= 3) 1 else 0, runner.stopCount)
            link.release(RunEndReason.Ran(ExecutionResult.Cancelled(emptyList())))
        }
    }

    @Test
    fun statusChangesNeverStopALaterRunAndAreUnsubscribed() = runTest {
        for (match in listOf(true, false)) {
            val runner = runnerRunning(if (match) ctx.executionId else "new")
            val events = MutableSharedFlow<Int>(extraBufferCapacity = 16)
            val guard = ThermalGuard(runner, backgroundScope, { null }, events)
            assertTrue(guard.evaluate(ctx) is Verdict.Pass)
            val link = guard.engage(ctx) as EngageResult.Engaged
            runCurrent()
            assertEquals(1, events.subscriptionCount.value)
            for (v in listOf(0, 1, 2, 1, 3, 4, 5, 6)) events.emit(v)
            runCurrent()
            assertEquals(if (match) 1 else 0, runner.stopCount)
            link.release(RunEndReason.Ran(ExecutionResult.Cancelled(emptyList())))
            assertEquals(0, events.subscriptionCount.value)
        }
    }

    @Test
    fun manualEndRemovesListenerBeforeAnyHighStatus() = runTest {
        val runner = runnerRunning()
        val events = MutableSharedFlow<Int>()
        val guard = ThermalGuard(runner, backgroundScope, { 1 }, events)
        val link = guard.engage(ctx) as EngageResult.Engaged
        runCurrent()
        link.release(RunEndReason.Ran(ExecutionResult.Cancelled(emptyList())))
        events.emit(5)
        runCurrent()
        assertEquals(0, runner.stopCount)
        assertEquals(0, events.subscriptionCount.value)
    }
}
