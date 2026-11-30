package com.aliothmoon.maafw.remote

import com.aliothmoon.maafw.runner.runPlanWireJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Uses a monotonic clock. Recognition misses are normal polling and never count as hard failures. */
internal class TaskExecutionGuard(
    private val entry: String,
    private val timeoutMillis: Long,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var taskId = 0L
    private var lastRoundAt = clock()
    private var reason: String? = null
    private val failures = mutableMapOf<String, ArrayDeque<Long>>()
    private val seenFailures = linkedSetOf<Long>()
    private val seenProgress = linkedSetOf<Long>()
    private val activeBattles = mutableSetOf<String>()
    private var richRoomSettled = false
    private var richRoomReturning = false
    private var richRoomBattleObserved = false
    private var richRoomSweepClicked = false
    private var richRoomSweepConfirmed = false

    fun onEvent(message: String, details: String) {
        if (message != "Tasker.Task.Starting" && message != "Node.PipelineNode.Failed" &&
            !(message == "Node.Action.Succeeded" && (mayContainRoundProgress(details) ||
                entry == "rich_room" && RICH_EVENT_NEEDLES.any { details.contains(it) }))
        ) return
        val data = runPlanWireJson.parseToJsonElement(details) as? JsonObject ?: return
        val id = (data["task_id"] as? JsonPrimitive)?.longOrNull ?: return
        val name = (data["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val key = if (message == "Node.Action.Succeeded") "action_id" else "node_id"
        val nodeId = (data[key] as? JsonPrimitive)?.longOrNull ?: 0L
        when (message) {
            "Tasker.Task.Starting" -> bindTask((data["entry"] as? JsonPrimitive)?.contentOrNull.orEmpty(), id)
            "Node.PipelineNode.Failed" -> nodeFailed(id, name, nodeId)
            "Node.Action.Succeeded" -> actionSucceeded(id, name, nodeId)
        }
    }

    @Synchronized
    fun bindTask(candidateEntry: String, id: Long) {
        if (taskId == 0L && candidateEntry == entry && id > 0L) taskId = id
    }

    @Synchronized
    fun nodeFailed(id: Long, nodeName: String, nodeId: Long) {
        if (id != taskId || taskId == 0L || nodeName.isBlank() || nodeId <= 0L || reason != null) return
        if (!remember(seenFailures, nodeId)) return
        val now = clock()
        val recent = failures.getOrPut(nodeName) { ArrayDeque() }
        while (recent.isNotEmpty() && now - recent.first() > FAILURE_WINDOW_MILLIS) recent.removeFirst()
        recent.addLast(now)
        if (recent.size >= MAX_FAILURES) {
            reason = "节点「$nodeName」在短时间内重复失败 $MAX_FAILURES 次，已中止当前任务"
        }
    }

    @Synchronized
    fun actionSucceeded(id: Long, nodeName: String, nodeId: Long) {
        if (id != taskId || taskId == 0L || nodeId <= 0L || reason != null) return
        if (entry == "rich_room") {
            if (nodeName in RICH_BATTLE_NODES) {
                richRoomSettled = false
                richRoomReturning = false
                richRoomBattleObserved = nodeName == "rich_room_in_fight"
                richRoomSweepClicked = false
                richRoomSweepConfirmed = false
            }
            if (nodeName == "rich_room_confirm_above_kage_sweep") richRoomSweepClicked = true
            if (nodeName == "rich_room_without_confirm_above_kage_sweep" && richRoomSweepClicked) richRoomSweepConfirmed = true
            if (nodeName == "rich_room_complete_challenge" ||
                nodeName in RICH_COMPLETION_NODES && (richRoomBattleObserved || richRoomSweepConfirmed)
            ) richRoomSettled = true
            if (nodeName in RICH_RETURN_NODES) richRoomReturning = true
        }
        if (nodeName in BATTLE_PHASES) {
            activeBattles += nodeName
            return
        }
        val counter = nodeName in ROUND_PROGRESS_NODES
        val finished = activeBattles.filter { nodeName in BATTLE_PHASES.getValue(it) }
        if (!counter && finished.isEmpty()) return
        if (!remember(seenProgress, nodeId)) return
        // Counted rounds or a verified battle-to-result transition count as progress, including losses.
        if (counter) activeBattles.clear() else activeBattles.removeAll(finished.toSet())
        lastRoundAt = clock()
        failures.clear()
        seenFailures.clear()
    }

    @Synchronized
    fun failureReason(): String? {
        if (reason == null && clock() - lastRoundAt >= timeoutMillis) {
            reason = "单项任务超时，已中止当前任务"
        }
        return reason
    }

    /** A settlement is evidence of completed content, never evidence of a successful exit. */
    @Synchronized
    fun completedBeforeReturnFailure(): Boolean = entry == "rich_room" && richRoomSettled && richRoomReturning

    private fun remember(ids: MutableSet<Long>, id: Long): Boolean {
        if (!ids.add(id)) return false
        if (ids.size > 256) ids.remove(ids.first())
        return true
    }

    companion object {
        const val MAX_FAILURES = 3
        const val FAILURE_WINDOW_MILLIS = 180_000L
        val ROUND_PROGRESS_NODES = setOf("point_race_counter", "secret_realm_counter", "win_counter", "win_to_entry")
        val BATTLE_PHASES = mapOf(
            "weekly_win_match_fighting" to setOf("battle_end"),
            "secret_realm_in_fight" to setOf("secret_realm_wasted"),
        )
        private val progressEventNames = ROUND_PROGRESS_NODES + BATTLE_PHASES.keys + BATTLE_PHASES.values.flatten()
        private val progressEventNeedles = progressEventNames.map { "\"$it\"" }
        fun mayContainRoundProgress(details: String): Boolean = progressEventNeedles.any { details.contains(it) }
        private val RICH_COMPLETION_NODES = setOf("rich_room_finished", "rich_room_complete_challenge", "rich_room_dismiss_result")
        private val RICH_BATTLE_NODES = setOf("challenge_rich_room", "rich_room_in_fight")
        private val RICH_RETURN_NODES = setOf("rich_room_return_home", "rich_room_return_home_verify", "back_main_screen", "back_main_screen_and_stop")
        private val RICH_EVENT_NEEDLES = (RICH_COMPLETION_NODES + RICH_BATTLE_NODES + RICH_RETURN_NODES +
            setOf("rich_room_confirm_above_kage_sweep", "rich_room_without_confirm_above_kage_sweep")).map { "\"$it\"" }
    }
}
