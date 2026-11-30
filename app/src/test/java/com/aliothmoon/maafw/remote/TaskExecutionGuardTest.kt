package com.aliothmoon.maafw.remote

import org.junit.Assert.*
import org.junit.Test
import com.aliothmoon.maafw.runner.runPlanWireJson
import kotlinx.serialization.json.*

class TaskExecutionGuardTest {
    private var now = 0L
    private fun guard(timeout: Long = 1_800_000L) = TaskExecutionGuard("entry", timeout) { now }.apply { bindTask("entry", 10) }

    private fun richGuard() = TaskExecutionGuard("rich_room", 1_800_000L) { now }.apply { bindTask("rich_room", 10) }

    @Test fun `verified rich settlement and return stage can be distinguished from an unfinished task`() {
        val g = richGuard()
        g.onEvent("Node.Action.Succeeded", """{"task_id":10,"name":"rich_room_return_home","action_id":1}""")
        assertFalse(g.completedBeforeReturnFailure())
        g.onEvent("Node.Action.Succeeded", """{"task_id":10,"name":"rich_room_complete_challenge","action_id":2}""")
        assertTrue(g.completedBeforeReturnFailure())
        repeat(3) { g.nodeFailed(10, "return_home_final_check", it + 10L) }
        assertNotNull(g.failureReason()) // Settlement never disables the loop guard.
        assertTrue(g.completedBeforeReturnFailure())
    }

    @Test fun `activity page and failed clicks are not settlement evidence`() {
        val g = richGuard()
        g.actionSucceeded(10, "rich_room_return_home", 1)
        g.actionSucceeded(10, "rich_room_peace", 2)
        g.onEvent("Node.Action.Failed", """{"task_id":10,"name":"rich_room_complete_challenge","action_id":3}""")
        g.actionSucceeded(10, "rich_room_dismiss_result", 4)
        assertFalse(g.completedBeforeReturnFailure())
    }

    @Test fun `settlement evidence cannot leak across tasks or a restarted battle`() {
        val g = richGuard()
        g.actionSucceeded(9, "rich_room_complete_challenge", 1)
        g.actionSucceeded(10, "rich_room_return_home", 2)
        assertFalse(g.completedBeforeReturnFailure())
        g.actionSucceeded(10, "rich_room_in_fight", 3)
        g.actionSucceeded(10, "rich_room_finished", 4)
        g.actionSucceeded(10, "rich_room_return_home", 5)
        assertTrue(g.completedBeforeReturnFailure())
        g.actionSucceeded(10, "challenge_rich_room", 6)
        assertFalse(g.completedBeforeReturnFailure())
        val other = guard()
        other.actionSucceeded(10, "rich_room_complete_challenge", 5)
        other.actionSucceeded(10, "rich_room_return_home", 6)
        assertFalse(other.completedBeforeReturnFailure())
    }

    @Test fun `a click-to-exit prompt needs a confirmed sweep or an observed battle`() {
        val g = richGuard()
        g.onEvent("Node.Action.Succeeded", """{"task_id":10,"name":"rich_room_confirm_above_kage_sweep","action_id":1}""")
        g.onEvent("Node.Action.Succeeded", """{"task_id":10,"name":"rich_room_without_confirm_above_kage_sweep","action_id":2}""")
        g.onEvent("Node.Action.Succeeded", """{"task_id":10,"name":"rich_room_return_home","action_id":3}""")
        g.onEvent("Node.Action.Succeeded", """{"task_id":10,"name":"rich_room_dismiss_result","action_id":4}""")
        assertTrue(g.completedBeforeReturnFailure())
        val noSweep = richGuard()
        noSweep.actionSucceeded(10, "rich_room_without_confirm_above_kage_sweep", 1)
        noSweep.actionSucceeded(10, "rich_room_return_home", 2)
        noSweep.actionSucceeded(10, "rich_room_dismiss_result", 3)
        assertFalse(noSweep.completedBeforeReturnFailure())
    }

    @Test fun `three hard failures of one node interrupt a retry loop`() {
        val g = guard()
        repeat(2) { g.nodeFailed(10, "claim", it + 1L); now += 1000 }
        assertNull(g.failureReason())
        g.nodeFailed(10, "claim", 3)
        assertTrue(g.failureReason()!!.contains("claim"))
    }

    @Test fun `ordinary successful nodes do not hide repeated failures`() {
        val g = guard()
        repeat(3) {
            g.nodeFailed(10, "claim", it + 1L)
            g.actionSucceeded(10, "close_dialog", it + 10L)
        }
        assertNotNull(g.failureReason())
    }

    @Test fun `duplicate failure notifications count once`() {
        val g = guard()
        repeat(20) { g.nodeFailed(10, "claim", 1) }
        assertNull(g.failureReason())
    }

    @Test fun `different failing nodes and stale tasks are not combined`() {
        val g = guard()
        repeat(3) { g.nodeFailed(9, "claim", it + 1L) }
        repeat(3) { g.nodeFailed(10, "node-$it", it + 10L) }
        assertNull(g.failureReason())
    }

    @Test fun `old failures outside the retry window expire`() {
        val g = guard()
        repeat(3) { g.nodeFailed(10, "claim", it + 1L); now += 180_001 }
        assertNull(g.failureReason())
    }

    @Test fun `a silent task eventually times out`() {
        val g = guard(10_000)
        now = 10_000
        assertTrue(g.failureReason()!!.contains("超时"))
    }

    @Test fun `successful clicking loops cannot keep the timeout alive`() {
        val g = guard(10_000)
        repeat(11) { g.actionSucceeded(10, "领取奖励", it + 1L); now += 1000 }
        assertNotNull(g.failureReason())
    }

    @Test fun `many legitimate battle rounds may take longer than one task interval`() {
        val g = guard(10_000)
        repeat(100) {
            now += 9000
            assertNull(g.failureReason())
            g.actionSucceeded(10, "secret_realm_counter", it + 1L)
        }
        assertNull(g.failureReason())
    }

    @Test fun `rounds in every supported battle mode reset the timer`() {
        TaskExecutionGuard.ROUND_PROGRESS_NODES.forEach { name ->
            now = 0
            val g = guard(10_000)
            now = 9000
            g.actionSucceeded(10, name, 1)
            now = 15_000
            assertNull(name, g.failureReason())
        }
    }

    @Test fun `duplicate progress and foreign progress do not extend the deadline`() {
        val g = guard(10_000)
        now = 5000
        g.actionSucceeded(10, "win_counter", 1)
        now = 14_000
        g.actionSucceeded(10, "win_counter", 1)
        g.actionSucceeded(20, "win_counter", 2)
        now = 15_000
        assertNotNull(g.failureReason())
    }

    @Test fun `finished rounds clear retry failures from the previous round`() {
        val g = guard()
        repeat(10) {
            g.nodeFailed(10, "transient", it * 2L + 1)
            g.actionSucceeded(10, "point_race_counter", it * 2L + 2)
        }
        assertNull(g.failureReason())
    }

    @Test fun `failure remains sticky once the guard has tripped`() {
        val g = guard(1000)
        now = 1000
        val reason = g.failureReason()
        g.actionSucceeded(10, "win_counter", 1)
        assertEquals(reason, g.failureReason())
    }

    @Test fun `unrelated entry cannot bind the guard`() {
        val g = TaskExecutionGuard("wanted", 10_000) { now }
        g.bindTask("cleanup", 1)
        repeat(3) { g.nodeFailed(1, "cleanup", it + 1L) }
        assertNull(g.failureReason())
        g.bindTask("wanted", 2)
        repeat(3) { g.nodeFailed(2, "wanted", it + 1L) }
        assertNotNull(g.failureReason())
    }

    @Test fun `losing real rounds still resets the timeout`() {
        TaskExecutionGuard.BATTLE_PHASES.forEach { (start, results) ->
            now = 0
            val g = guard(10_000)
            repeat(20) { round ->
                g.actionSucceeded(10, start, round * 2L + 1)
                now += 9000
                g.actionSucceeded(10, results.first(), round * 2L + 2)
                assertNull(g.failureReason())
            }
        }
    }

    @Test fun `stuck result screens cannot repeatedly extend the timeout`() {
        val g = guard(10_000)
        g.actionSucceeded(10, "weekly_win_match_fighting", 1)
        now = 5000
        g.actionSucceeded(10, "battle_end", 2)
        repeat(11) { g.actionSucceeded(10, "battle_end", it + 10L); now += 1000 }
        assertNotNull(g.failureReason())
    }

    @Test fun `staying in combat cannot keep the timeout alive`() {
        val g = guard(10_000)
        repeat(11) { g.actionSucceeded(10, "weekly_win_match_fighting", it + 1L); now += 1000 }
        assertNotNull(g.failureReason())
    }
    @Test fun `real MaaFramework failure events trigger the guard through its event adapter`() {
        val source = javaClass.classLoader!!.getResourceAsStream("guard-native-failures.json")!!.bufferedReader().use { it.readText() }
        val frames = runPlanWireJson.parseToJsonElement(source).jsonArray
        val id = frames.first().jsonObject.getValue("task_id").jsonPrimitive.long
        val g = TaskExecutionGuard("guard_loop", 10_000) { now }
        g.onEvent("Tasker.Task.Starting", """{"entry":"guard_loop","task_id":$id}""")
        frames.take(2).forEach { g.onEvent("Node.PipelineNode.Failed", it.toString()) }
        assertNull(g.failureReason())
        g.onEvent("Node.PipelineNode.Failed", frames.last().toString())
        assertNotNull(g.failureReason())
    }

    @Test fun `recognition misses in real event-shaped data are not hard failures`() {
        val source = javaClass.classLoader!!.getResourceAsStream("guard-native-failures.json")!!.bufferedReader().use { it.readText() }
        val frame = runPlanWireJson.parseToJsonElement(source).jsonArray.first().jsonObject
        val id = frame.getValue("task_id").jsonPrimitive.long
        val g = TaskExecutionGuard("guard_loop", 10_000) { now }
        g.bindTask("guard_loop", id)
        repeat(100) { g.onEvent("Node.Recognition.Failed", frame.toString()) }
        assertNull(g.failureReason())
    }

    @Test fun `native action success resets rounds before the whole pipeline has finished`() {
        val g = guard(10_000)
        now = 9000
        g.onEvent("Node.Action.Succeeded", """{"name":"secret_realm_counter","task_id":10,"action_id":500000001,"action_details":{"action":"Custom","success":true}}""")
        now = 15_000
        assertNull(g.failureReason())
    }

}
