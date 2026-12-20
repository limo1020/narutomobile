package com.aliothmoon.maafw.service

import android.app.KeyguardManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import com.aliothmoon.maafw.privileged.RemoteServiceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

internal fun lockConfirmed(showing: Boolean, secure: Boolean, deviceLocked: Boolean): Boolean =
    showing && (!secure || deviceLocked)

internal fun releasePanel(running: Boolean, interactive: Boolean, panelOff: Boolean, locked: Boolean) =
    !running || !interactive || !panelOff || !locked

/** Lives exactly as long as an explicit "lock and run" action in the run foreground service. */
internal class LockedRunPanel(
    context: Context,
    private val scope: CoroutineScope,
    private val eligible: () -> Boolean,
    private val onUnavailable: () -> Unit,
) {
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private var job: Job? = null
    private var held = false

    private fun locked(): Boolean {
        val manager = keyguard ?: return false
        return lockConfirmed(manager.isKeyguardLocked, manager.isDeviceSecure, manager.isDeviceLocked)
    }

    private fun panelOff() = displays?.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_OFF

    fun request() {
        if (job?.isCompleted == false || !eligible()) return
        val remote = RemoteServiceManager.serviceOrNull()
        if (Build.VERSION.SDK_INT < 37 || remote == null || power?.isInteractive != true ||
            keyguard?.isKeyguardLocked != false || panelOff()
        ) return onUnavailable()

        job = scope.launch {
            try {
                if (!eligible()) return@launch
                if (!withContext(Dispatchers.IO) { remote.lockForBackgroundRun() }) {
                    onUnavailable()
                    return@launch
                }
                // No unlock attempts. Wait briefly for Android to confirm the actual keyguard.
                val confirmed = withTimeoutOrNull(2_800L) {
                    while (eligible() && power.isInteractive && !locked()) delay(100L)
                    eligible() && power.isInteractive && locked()
                }
                if (confirmed != true || !withContext(Dispatchers.IO) { remote.setLockedPanelOff(true) }) {
                    onUnavailable()
                    return@launch
                }
                val active = withTimeoutOrNull(1_100L) {
                    while (eligible() && power.isInteractive && !panelOff()) delay(80L)
                    !releasePanel(eligible(), power.isInteractive, panelOff(), locked())
                }
                if (active != true) {
                    onUnavailable()
                    return@launch
                }
                held = true
                Timber.i("Task running with keyguard locked and built-in panel off")
                awaitCancellation()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                Timber.w(e, "Cannot enter locked run")
                onUnavailable()
            } finally {
                held = false
                // Restore the OS policy even on cancellation in the middle of the Binder call.
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { remote.setLockedPanelOff(false) }
                        .onFailure { Timber.w(it, "Could not return panel control to Android") }
                }
            }
        }
    }

    fun onChange() {
        if (held && releasePanel(eligible(), power?.isInteractive == true, panelOff(), locked())) cancel()
    }

    fun cancel() {
        job?.cancel()
    }
}
