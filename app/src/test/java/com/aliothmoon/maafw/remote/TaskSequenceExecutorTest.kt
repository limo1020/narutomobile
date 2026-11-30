package com.aliothmoon.maafw.remote

import com.aliothmoon.maafw.runner.RunOutcome
import com.aliothmoon.maafw.runner.RuntimeTaskPayload
import org.junit.Assert.*
import org.junit.Test

class TaskSequenceExecutorTest {
    private val richTask = RuntimeTaskPayload("丰饶之间", "rich_room", emptyList())
    private val tasks = listOf("组织", "火影集会所", "积分赛").map {
        RuntimeTaskPayload(it, it, emptyList())
    }

    private class Scenario {
        var stopped = false
        val calls = mutableListOf<String>()
        val results = mutableListOf<Pair<String, Boolean>>()
        val recovering = mutableListOf<Pair<String, String?>>()
        var execute: (RuntimeTaskPayload) -> TaskAttempt = { TaskAttempt(true, "ok") }
        var recover: () -> Boolean = { true }
        var prepare: () -> Boolean = { true }

        fun run(tasks: List<RuntimeTaskPayload>, automatic: Boolean = true) = TaskSequenceExecutor.run(
            tasks = tasks,
            recoverAfterFailure = automatic,
            isUserStopped = { stopped },
            execute = { calls += "execute:${it.taskName}"; execute(it) },
            recoverToHome = { task, next ->
                recovering += task.taskName to next?.taskName
                calls += "recover"
                recover()
            },
            onStarted = { task, _ -> calls += "start:${task.taskName}" },
            onFinished = { task, result, cancelled ->
                results += task.taskName to result.success
                calls += "finish:${task.taskName}:${result.success}:$cancelled"
            },
            prepareBeforeTasks = { prepare() },
        )
    }

    @Test fun `failure automatically verifies home before the next task and keeps failure in results`() {
        val s = Scenario().apply {
            execute = { TaskAttempt(it.taskName != "火影集会所", "result") }
        }
        val result = s.run(tasks)
        assertEquals(RunOutcome.COMPLETED_WITH_FAILURES, result.outcome)
        assertEquals(listOf("组织" to true, "火影集会所" to false, "积分赛" to true), s.results)
        assertEquals(listOf("火影集会所" to "积分赛"), s.recovering)
        assertEquals(listOf(
            "start:组织", "execute:组织", "finish:组织:true:false",
            "start:火影集会所", "execute:火影集会所", "finish:火影集会所:false:false",
            "recover", "start:积分赛", "execute:积分赛", "finish:积分赛:true:false",
        ), s.calls)
    }

    @Test fun `failed recovery stops without running any later task`() {
        val s = Scenario().apply {
            execute = { TaskAttempt(false, "failed") }
            recover = { false }
        }
        val result = s.run(tasks)
        assertEquals(RunOutcome.FAILED, result.outcome)
        assertTrue(result.reason.contains("主页"))
        assertEquals(listOf("组织" to false), s.results)
        assertEquals(1, s.calls.count { it == "recover" })
        assertFalse(s.calls.contains("start:火影集会所"))
    }

    @Test fun `disabled automatic handling stops at the failed task`() {
        val s = Scenario().apply { execute = { TaskAttempt(false, "failed") } }
        assertEquals(RunOutcome.COMPLETED_WITH_FAILURES, s.run(tasks, automatic = false).outcome)
        assertEquals(listOf("组织" to false), s.results)
        assertFalse(s.calls.contains("recover"))
    }

    @Test fun `manual stop during a task never starts recovery or the next task`() {
        val s = Scenario().apply {
            execute = { stopped = true; TaskAttempt(false, "stopped") }
        }
        assertEquals(RunOutcome.CANCELLED, s.run(tasks).outcome)
        assertEquals(listOf("start:组织", "execute:组织", "finish:组织:false:true"), s.calls)
    }

    @Test fun `manual stop during recovery stays stopped even if recovery reports success`() {
        val s = Scenario().apply {
            execute = { TaskAttempt(false, "failed") }
            recover = { stopped = true; true }
        }
        assertEquals(RunOutcome.CANCELLED, s.run(tasks).outcome)
        assertFalse(s.calls.contains("start:火影集会所"))
    }

    @Test fun `manual stop during unsuccessful recovery is cancellation`() {
        val s = Scenario().apply {
            execute = { TaskAttempt(false, "failed") }
            recover = { stopped = true; false }
        }
        assertEquals(RunOutcome.CANCELLED, s.run(tasks).outcome)
    }

    @Test fun `stopped before the run posts no work`() {
        val s = Scenario().apply { stopped = true }
        assertEquals(RunOutcome.CANCELLED, s.run(tasks).outcome)
        assertTrue(s.calls.isEmpty())
    }

    @Test fun `successful tasks do not trigger recovery`() {
        val s = Scenario()
        assertEquals(RunOutcome.COMPLETED, s.run(tasks).outcome)
        assertEquals(3, s.results.size)
        assertFalse(s.calls.contains("recover"))
    }

    @Test fun `each failed task is skipped once without replaying earlier tasks`() {
        val s = Scenario().apply { execute = { TaskAttempt(false, "failed") } }
        assertEquals(RunOutcome.COMPLETED_WITH_FAILURES, s.run(tasks).outcome)
        assertEquals(tasks.map { it.taskName to false }, s.results)
        assertEquals(3, s.calls.count { it == "recover" })
        assertEquals(3, s.calls.count { it.startsWith("execute:") })
    }

    @Test fun `game preparation and verified home happen before the selected task is announced`() {
        val s = Scenario().apply { prepare = { calls += "verified-home"; true } }
        assertEquals(RunOutcome.COMPLETED, s.run(tasks.drop(1)).outcome)
        assertEquals("verified-home", s.calls.first())
        assertEquals("start:火影集会所", s.calls[1])
        assertEquals(listOf("火影集会所" to true, "积分赛" to true), s.results)
    }

    @Test fun `failed home preparation cannot be skipped by automatic recovery`() {
        val s = Scenario().apply { prepare = { false } }
        val result = s.run(tasks, automatic = true)
        assertEquals(RunOutcome.FAILED, result.outcome)
        assertTrue(result.reason.contains("均未执行"))
        assertTrue(s.calls.isEmpty())
        assertTrue(s.results.isEmpty())
    }

    @Test fun `manual stop during preparation prevents every selected task`() {
        val s = Scenario().apply { prepare = { stopped = true; false } }
        assertEquals(RunOutcome.CANCELLED, s.run(tasks).outcome)
        assertTrue(s.calls.isEmpty())
    }

    @Test fun `a stop arriving at successful preparation still prevents task execution`() {
        val s = Scenario().apply { prepare = { stopped = true; true } }
        assertEquals(RunOutcome.CANCELLED, s.run(tasks).outcome)
        assertTrue(s.calls.isEmpty())
    }

    @Test fun `completed rich content is finished once only after independently confirmed home`() {
        val s = Scenario().apply { execute = {
            if (it.entry == "rich_room") TaskAttempt(false, "exit failed", completedBeforeReturnFailure = true)
            else TaskAttempt(true, "ok")
        } }
        assertEquals(RunOutcome.COMPLETED, s.run(listOf(richTask, tasks.first())).outcome)
        assertEquals(listOf("丰饶之间" to true, "组织" to true), s.results)
        assertEquals(1, s.calls.count { it == "execute:丰饶之间" })
        assertTrue(s.calls.indexOf("recover") < s.calls.indexOf("finish:丰饶之间:true:false"))
        assertTrue(s.calls.indexOf("finish:丰饶之间:true:false") < s.calls.indexOf("start:组织"))
    }

    @Test fun `settlement without confirmed home stays failed and blocks later tasks`() {
        val s = Scenario().apply {
            execute = { TaskAttempt(false, "exit failed", completedBeforeReturnFailure = true) }
            recover = { false }
        }
        assertEquals(RunOutcome.FAILED, s.run(listOf(richTask, tasks.first())).outcome)
        assertEquals(listOf("丰饶之间" to false), s.results)
        assertFalse(s.calls.contains("start:组织"))
    }

    @Test fun `returning home without settlement evidence does not turn a failed task into success`() {
        val s = Scenario().apply { execute = { TaskAttempt(false, "unfinished") } }
        assertEquals(RunOutcome.COMPLETED_WITH_FAILURES, s.run(listOf(richTask)).outcome)
        assertEquals(listOf("丰饶之间" to false), s.results)
    }

    @Test fun `a stopped completed task is never reported as successful`() {
        val s = Scenario().apply {
            execute = { TaskAttempt(false, "exit failed", completedBeforeReturnFailure = true) }
            recover = { stopped = true; true }
        }
        assertEquals(RunOutcome.CANCELLED, s.run(listOf(richTask, tasks.first())).outcome)
        assertEquals(listOf("丰饶之间" to false), s.results)
        assertTrue(s.calls.last().endsWith(":false:true"))
    }

    @Test fun `a hung engine and disabled automatic recovery cannot be overridden by settlement evidence`() {
        val hung = Scenario().apply { execute = { TaskAttempt(false, "engine stuck", canRecover = false, completedBeforeReturnFailure = true) } }
        assertEquals(RunOutcome.FAILED, hung.run(listOf(richTask)).outcome)
        assertFalse(hung.calls.contains("recover"))
        val off = Scenario().apply { execute = { TaskAttempt(false, "exit failed", completedBeforeReturnFailure = true) } }
        assertEquals(RunOutcome.COMPLETED_WITH_FAILURES, off.run(listOf(richTask), automatic = false).outcome)
        assertFalse(off.calls.contains("recover"))
    }
}
