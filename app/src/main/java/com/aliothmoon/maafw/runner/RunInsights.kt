package com.aliothmoon.maafw.runner

import com.aliothmoon.maafw.MaaDispatchers
import com.aliothmoon.maafw.domain.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Base64

/** IDs only. The launcher rechecks this offer against the live configuration under its gate. */
data class CatchUpRequest(val configurationId: RunConfigurationId, val round: String, val selected: Set<String>)
enum class Remainder { NotStarted, Failed, Interrupted, Unconfirmed }
data class CatchUpItem(val id: String, val label: String, val reason: Remainder)
data class CatchUpOffer(val configurationId: RunConfigurationId, val round: String, val items: List<CatchUpItem>) {
    fun request(selected: Set<String>) = CatchUpRequest(configurationId, round, selected.toSet())
}

@Serializable
internal data class PreviousRun(
    val fingerprint: String,
    val round: String,
    val day: Long,
    val pending: Map<String, Remainder> = emptyMap(),
    val durations: Map<String, List<Long>> = emptyMap(),
)

internal data class HistoryKey(val id: RunConfigurationId, val fingerprint: String, val singleAccount: Boolean) {
    companion object {
        fun of(definition: ProjectDefinition, config: UserConfiguration, id: RunConfigurationId?): HistoryKey? {
            val active = config.configuration(id) ?: return null
            val runnable = active.tasks.filter { it.enabled }
            val ids = runnable.map { it.instanceId }
            if (ids.isEmpty() || ids.any(String::isBlank) || ids.distinct().size != ids.size) return null
            val entries = runnable.map { definition.task(it.taskName)?.entry }
            // Only the digest is persisted. Never write options, account data or display names.
            val input = config.copy(
                activeConfigurationId = active.id, themeMode = ThemeMode.System, welcomeFingerprint = null,
                configurations = listOf(active.copy(name = "", tasks = runnable.map { it.copy(customLabel = null) })),
            )
            val hash = MessageDigest.getInstance("SHA-256")
            hash.update(Json.encodeToString(listOf(definition.name, definition.version) + entries).toByteArray())
            val digest = Base64.getUrlEncoder().withoutPadding().encodeToString(hash.digest(Json.encodeToString(input).toByteArray()))
            return HistoryKey(active.id, digest, "switch_account" !in entries && entries.count { it == "start_up" } <= 1)
        }
    }

    fun matching(book: Map<String, PreviousRun>) = book[id.value]?.takeIf { it.fingerprint == fingerprint }
    fun offer(book: Map<String, PreviousRun>, config: ResolvedRunConfiguration, day: Long): CatchUpOffer? {
        val previous = matching(book) ?: return null
        if (!singleAccount || config.id != id || previous.day != day || previous.pending.isEmpty()) return null
        val items = config.tasks.filter { it.effectiveEnabled }.mapNotNull { task ->
            previous.pending[task.instanceId]?.let { CatchUpItem(task.instanceId, task.label, it) }
        }
        return if (items.isEmpty()) null else CatchUpOffer(id, previous.round, items)
    }
    fun allows(previous: PreviousRun?, request: CatchUpRequest, day: Long): Boolean =
        singleAccount && previous != null && previous.fingerprint == fingerprint && previous.day == day &&
            request.configurationId == id && previous.round == request.round && request.selected.isNotEmpty() &&
            previous.pending.keys.containsAll(request.selected)
}

/** Each result is matched to the exact ordinal and instance. A failed cleanup is never proof
 * that a reward is safe to claim again. Only untouched tasks are preselected in the UI. */
internal class RoundSnapshot(
    val key: HistoryKey,
    private val prior: PreviousRun?,
    private val selected: Set<String>?,
    private val day: Long,
) {
    fun typical(tasks: List<RuntimeTask>) = tasks.map { prior?.durations?.get(it.instanceId)?.median() }

    fun finish(plan: RunPlan, round: String, state: RunnerState): PreviousRun {
        val presentation = state.presentation?.takeIf { it.executionId == round }
        val result = state.latestResult
        val results = result?.taskResults.orEmpty()
        val pending = if (selected != null) prior?.pending.orEmpty().toMutableMap() else mutableMapOf()
        val durations = prior?.durations.orEmpty().toMutableMap()
        val ordered = presentation != null && results.size <= plan.tasks.size &&
            results.indices.all { results[it].taskName == plan.tasks[it].taskName }
        plan.tasks.forEachIndexed { i, task ->
            val id = task.instanceId ?: return@forEachIndexed
            val row = results.getOrNull(i)
            val reason = when {
                !ordered -> Remainder.Unconfirmed
                i == presentation.cancelledIndex -> Remainder.Interrupted
                row != null && row.success -> null
                row != null -> Remainder.Failed
                result is ExecutionResult.Failed || result is ExecutionResult.Completed -> Remainder.Unconfirmed
                else -> Remainder.NotStarted
            }
            if (reason == null) {
                pending.remove(id)
                val ms = presentation?.observedMs?.getOrNull(i)
                if (ms != null && ms in 1..10_800_000L) durations[id] = (durations[id].orEmpty() + ms).takeLast(7)
            } else if (key.singleAccount && task.entry != "start_up" && task.entry != "switch_account") {
                // A previously attempted task stays opt-in even if a later retry stopped before it.
                if (reason != Remainder.NotStarted || id !in pending) pending[id] = reason
            }
        }
        return PreviousRun(key.fingerprint, round, day, pending, durations)
    }
}

private fun List<Long>.median(): Long? {
    if (isEmpty()) return null
    val s = sorted()
    return (s[(size - 1) / 2] + s[size / 2]) / 2
}

data class RemainingTime(val millis: Long, val approximate: Boolean)

/** Use completed successful samples only. Never predict that a running task has finished. */
fun RunPresentation.remaining(nowNs: Long): RemainingTime? {
    val i = activeIndex ?: return null
    if (endedNs != null || i !in labels.indices || typicalMs.size != labels.size) return null
    val recent = observedMs.filterNotNull()
    val fallback = recent.takeIf { it.size >= 2 }?.median()
    var total = 0L
    var approximate = false
    for (j in i until typicalMs.size) {
        val duration = typicalMs[j] ?: fallback?.also { approximate = true } ?: return null
        if (j == i) {
            val elapsed = (nowNs - (activeSinceNs ?: return null)).coerceAtLeast(0) / 1_000_000L
            if (elapsed >= duration) approximate = true
            total += (duration - elapsed).coerceAtLeast(1_000L)
        } else total += duration
    }
    return RemainingTime(total, approximate)
}

/** A small private file, one update at settlement. Never write on a timer or on recognition events.
 * RunLauncher serializes writers and waits for finalization before the next dispatch. */
class RunInsights(private val file: File, scope: CoroutineScope) {
    private val current = MutableStateFlow<Map<String, PreviousRun>>(emptyMap())
    internal val book = current.asStateFlow()
    private val loaded = scope.async(MaaDispatchers.IO) {
        if (file.isFile) runCatching {
            require(file.length() <= 2_000_000)
            current.value = Json.decodeFromString<Map<String, PreviousRun>>(file.readText())
        }.onFailure { Timber.w("Ignoring unreadable task history") }
    }
    internal suspend fun load(): Map<String, PreviousRun> {
        loaded.await()
        return current.value
    }

    internal suspend fun save(id: RunConfigurationId, latest: PreviousRun) = withContext(MaaDispatchers.IO) {
        val updated = current.value.entries.filterNot { it.key == id.value }.takeLast(11)
            .associate { it.key to it.value } + (id.value to latest)
        current.value = updated
        runCatching {
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(Json.encodeToString(updated))
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.onFailure {
            // Do not leave an older list of candidates available on a later startup.
            runCatching { file.delete() }
            Timber.w("Could not persist task history")
        }
        Unit
    }
}

internal fun today() = LocalDate.now().toEpochDay()
