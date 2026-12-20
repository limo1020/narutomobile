package com.aliothmoon.maafw.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.core.content.ContextCompat
import com.aliothmoon.maafw.domain.RunMode
import com.aliothmoon.maafw.privileged.RemoteServiceManager
import com.aliothmoon.maafw.runner.RunnerPhase
import com.aliothmoon.maafw.runner.isBusy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

internal fun shouldKeepCpu(phase: RunnerPhase, mode: RunMode, enabled: Boolean) =
    enabled && mode == RunMode.BACKGROUND && phase.isBusy && phase != RunnerPhase.Stopping

// A virtual display can remain interactive after the built-in panel is off.
internal fun primaryPanelOff(interactive: Boolean, state: Int?) =
    !interactive || state == Display.STATE_OFF || state == Display.STATE_DOZE ||
        state == Display.STATE_DOZE_SUSPEND || state == Display.STATE_ON_SUSPEND

internal enum class ScreenRunStatus { Inactive, Ready, Held, Denied, DisplayOff, LockFailed }

// Read the existing capture counter without acquiring an image. A display that the system
// reports as ON may still be suspended. Static content also produces no new frames.
internal suspend fun checkTaskDisplay(
    eligible: () -> Boolean,
    read: suspend () -> Long?,
): Boolean? {
    var first: Long? = null
    for (wait in longArrayOf(450L, 1_100L, 2_100L)) {
        delay(wait)
        if (!eligible()) return null
        val seq = read() ?: continue
        if (seq < 0L) continue
        if (first == null) first = seq else if (seq > first) return true
    }
    return false
}

/** The foreground service observes panel state. Only a user action may request a lock. */
internal class ScreenOffRun(
    private val context: Context,
    private val scope: CoroutineScope,
    private val running: () -> Boolean,
) {
    companion object {
        private const val LEASE_MS = 5 * 60_000L
        private val off = MutableStateFlow(false)
        val screenOff = off.asStateFlow()
        private val condition = MutableStateFlow(ScreenRunStatus.Inactive)
        val status = condition.asStateFlow()
    }

    private val power = context.getSystemService(PowerManager::class.java)
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val panelListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) update()
        }
    }
    private var registered = false
    private var renewal: Job? = null
    private var lock: PowerManager.WakeLock? = null
    private var panel: LockedRunPanel? = null
    fun lockForRun() {
        if (!registered || !running()) return
        val controller = panel ?: LockedRunPanel(context, scope, { registered && running() }) {
            if (registered && running()) condition.value = ScreenRunStatus.LockFailed
        }.also { panel = it }
        controller.request()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) panel?.cancel()
            update()
        }
    }

    fun start() {
        if (!registered) {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
            displays?.registerDisplayListener(panelListener, Handler(Looper.getMainLooper()))
        }
        update()
    }

    private fun panelOff() = primaryPanelOff(
        power?.isInteractive != false, displays?.getDisplay(Display.DEFAULT_DISPLAY)?.state
    )

    // Recheck the active run on phase changes, not only on screen broadcasts.
    fun update() {
        if (!registered) return
        off.value = panelOff()
        val enabled = running()
        if (enabled) panel?.onChange() else panel?.cancel()
        if (!off.value || !enabled) {
            release()
            condition.value = when {
                !enabled -> ScreenRunStatus.Inactive
                condition.value == ScreenRunStatus.Denied -> ScreenRunStatus.Denied
                condition.value == ScreenRunStatus.DisplayOff -> ScreenRunStatus.DisplayOff
                condition.value == ScreenRunStatus.LockFailed -> ScreenRunStatus.LockFailed
                else -> ScreenRunStatus.Ready
            }
            return
        }
        if (renewal?.isActive == true) return
        renewal = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var held: PowerManager.WakeLock? = null
            try {
                val manager = power ?: run {
                    condition.value = ScreenRunStatus.Denied
                    return@launch
                }
                val lease = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MAN:ScreenOffRun")
                lease.setReferenceCounted(false)
                held = lease
                lock = lease
                lease.acquire(LEASE_MS)
                condition.value = ScreenRunStatus.Held
                launch {
                    try {
                        val result = checkTaskDisplay({ registered && running() && panelOff() }) {
                            withContext(Dispatchers.IO) { RemoteServiceManager.serviceOrNull()?.taskFrameSequence() }
                        }
                        if (result == false && registered && running() && panelOff()) {
                            condition.value = ScreenRunStatus.DisplayOff
                            Timber.w("No new task frames observed after panel turned off")
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (e: Exception) {
                        Timber.w(e, "Unable to check the task display")
                    }
                }
                while (registered && running() && panelOff()) {
                    delay(LEASE_MS - 60_000L)
                    if (registered && running() && panelOff()) lease.acquire(LEASE_MS)
                }
            } catch (e: SecurityException) {
                condition.value = ScreenRunStatus.Denied
                Timber.w(e, "Screen-off CPU lock unavailable")
            } finally {
                // UNDISPATCHED can complete before the renewal field is assigned.
                if (lock === held) releaseLock()
            }
        }
    }

    private fun releaseLock() {
        lock?.let { if (it.isHeld) it.release() }
        lock = null
    }

    private fun release() {
        renewal?.cancel()
        renewal = null
        releaseLock()
    }

    fun stop() {
        if (registered) {
            registered = false
            displays?.unregisterDisplayListener(panelListener)
            context.unregisterReceiver(receiver)
        }
        panel?.cancel()
        panel = null
        release()
        off.value = false
        condition.value = ScreenRunStatus.Inactive
    }
}
