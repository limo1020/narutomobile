package com.aliothmoon.maafw.runner

import android.os.Build
import android.os.PowerManager
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.i18n.uiTextOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import timber.log.Timber

/** Use Android thermal status, never infer a device temperature from battery readings. */
internal class ThermalGuard(
    private val runner: RunnerPort,
    private val scope: CoroutineScope,
    private val current: () -> Int?,
    private val changes: Flow<Int>,
) : RunPrecheck, RunEnvHook {
    constructor(power: PowerManager?, runner: RunnerPort, scope: CoroutineScope) : this(
        runner, scope, {
            if (Build.VERSION.SDK_INT >= 29 && power != null) {
                kotlin.runCatching { power.currentThermalStatus }.getOrNull()
            } else null
        },
        callbackFlow {
            if (Build.VERSION.SDK_INT < 29 || power == null) {
                close()
                return@callbackFlow
            }
            val listener = PowerManager.OnThermalStatusChangedListener { trySend(it) }
            try {
                power.addThermalStatusListener(listener)
            } catch (e: RuntimeException) {
                Timber.w(e, "Thermal status unavailable")
                close()
                return@callbackFlow
            }
            // Cover a change between precheck and registration, including during countdown.
            runCatching { trySend(power.currentThermalStatus) }
            awaitClose { runCatching { power.removeThermalStatusListener(listener) } }
        },
    )

    override val id = "thermal"
    override val anchor = Anchor.AfterAccepted
    override val order = HookOrder.THERMAL
    override val gating = false

    override suspend fun evaluate(ctx: RunContext): Verdict =
        if ((current() ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE) {
            Verdict.Block(uiTextOf(R.string.thermal_block_start))
        } else Verdict.Pass

    override suspend fun engage(ctx: RunContext): EngageResult {
        val job = scope.launch {
            changes.firstOrNull { it >= PowerManager.THERMAL_STATUS_SEVERE } ?: return@launch
            val state = runner.state.value
            if (state.activeExecution?.executionId != ctx.executionId || state.phase != RunnerPhase.Running) {
                return@launch
            }
            ctx.journal.warn(ctx.executionId, uiTextOf(R.string.thermal_stop))
            ctx.stoppedAtLimit.set(true)
            if (runner.stop() is RunnerCommandResult.Rejected) {
                ctx.stoppedAtLimit.set(false)
                ctx.journal.error(ctx.executionId, uiTextOf(R.string.thermal_stop_failed))
            }
        }
        return EngageResult.Engaged { job.cancelAndJoin() }
    }
}
