package com.aliothmoon.maafw.ui.home

import com.aliothmoon.maafw.domain.ResolvedConfiguredTask
import com.aliothmoon.maafw.domain.ResolvedRunConfiguration
import com.aliothmoon.maafw.domain.RunConfigurationId
import com.aliothmoon.maafw.runner.*
import org.junit.Assert.*
import org.junit.Test

class RunOverviewTest {
    private val id = RunConfigurationId("config")
    private fun config(n: Int) = ResolvedRunConfiguration(id, "daily", true, List(n) {
        ResolvedConfiguredTask("id$it", "duplicate", "task $it", null, true, true, false, null, emptyList())
    })
    private val labels = listOf("start", "first", "second", "end")
    private val plan = RunPresentation("run", id, labels, 0L, activeIndex = 2)
    private val results = listOf(TaskResult("start", true), TaskResult("duplicate", false))
    private val live = ActiveExecution("run", id, "duplicate", 2, 4, results)
    private val running = RunnerState(RunnerPhase.Running, live, presentation = plan)

    @Test fun idleCountsAvailableInstancesOnly() {
        val c = config(5)
        val tasks = c.tasks.toMutableList()
        tasks[1] = tasks[1].copy(enabled = false)
        tasks[2] = tasks[2].copy(applicable = false)
        tasks[3] = tasks[3].copy(missingDefinition = true)
        val view = overviewOf(RunnerState(), c.copy(tasks = tasks), false)
        assertEquals(listOf("task 0", "task 4"), view.labels)
        assertEquals(listOf(StepState.Lit, StepState.Lit), view.steps)
    }

    @Test fun queueSizesAreNotPresetCounts() {
        for (count in listOf(0, 1, 2, 5, 21, 64, 256, 300)) {
            val c = config(count)
            assertEquals(count, overviewOf(RunnerState(), c, false).total)
            val livePlan = plan.copy(labels = c.tasks.map { it.label }, activeIndex = count - 1)
            val current = live.copy(totalTaskCount = count, completedTaskCount = 0, taskResults = emptyList())
            val view = overviewOf(running.copy(activeExecution = current, presentation = livePlan), c, true)
            assertEquals(count, view.total)
            assertEquals(if (count > 0) 1 else 0, view.steps.count { it == StepState.Active })
            assertNull(view.next)
        }
    }

    @Test fun resumedPlanTakesPrecedenceAndKeepsFailedSlot() {
        val view = overviewOf(running, config(21), true)
        assertEquals(listOf(StepState.Lit, StepState.Failed, StepState.Active, StepState.Pending), view.steps)
        assertEquals("second", view.labels[view.active!!])
        assertEquals("end", view.next)
        assertEquals(2, view.processed)
        assertEquals(1, view.failures)
    }

    @Test fun gapsAndStopDoNotPredictTheNextTask() {
        val gap = running.copy(presentation = plan.copy(activeIndex = null))
        for (s in listOf(gap, running.copy(phase = RunnerPhase.Stopping), running.copy(phase = RunnerPhase.Preparing))) {
            val view = overviewOf(s, config(4), true)
            assertNull(view.active)
            assertFalse(StepState.Active in view.steps)
        }
    }

    @Test fun cancelledTaskIsNeitherFailedNorCompleted() {
        val final = RunnerState(latestResult = ExecutionResult.Cancelled(results),
            presentation = plan.copy(cancelledIndex = 1).ended())
        val view = overviewOf(final, config(8), true)
        assertEquals(1, view.processed)
        assertEquals(0, view.failures)
        assertEquals(listOf(StepState.Lit, StepState.Pending, StepState.Pending, StepState.Pending), view.steps)
        assertEquals(8, overviewOf(final, config(8), false).total)
    }

    @Test fun finishedRoundNeverLeaksToAnotherConfiguration() {
        val done = RunnerState(latestResult = ExecutionResult.CompletedWithFailures(results),
            presentation = plan.ended())
        val other = config(8).copy(id = RunConfigurationId("other"))
        assertFalse(overviewOf(done, other, true).showingRun)
        assertEquals(8, overviewOf(done, other, true).total)
    }
    @Test fun slotsAreDistinctAndStayOnTheChart() {
        for (n in listOf(1, 2, 5, 19, 21, 48, 49, 128, 256, 300)) {
            val points = List(n) { orbitPoint(it, n) }
            assertEquals(n, points.distinct().size)
            assertTrue(points.all { it.x in 8f..382f && it.y in 24f..188f })
        }
    }
}
