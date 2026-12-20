package com.aliothmoon.maafw.privileged.direct

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.Process
import com.aliothmoon.maafw.IDirectSession
import com.aliothmoon.maafw.root.RootServiceBootstrapRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference

/** Holds only the application binding. Never retries in a loop or re-enables system settings. */
internal object DirectSessionClient {
    private val link = AtomicReference<Binding?>()
    private val client by lazy { Binder() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ongoing = MutableStateFlow(false)
    val retained = ongoing.asStateFlow()

    private class Binding(val app: Context, val token: String) : ServiceConnection {
        val ready = CompletableDeferred<IDirectSession?>()
        val intent = Intent(app, DirectSessionService::class.java)
        @Volatile var owner: IDirectSession? = null
        @Volatile var pid = Process.myPid()
        @Volatile var service: IBinder? = null
        @Volatile var bound = false
        var death: IBinder.DeathRecipient? = null

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            ready.complete(IDirectSession.Stub.asInterface(binder))
        }

        override fun onServiceDisconnected(name: ComponentName) = release(token)
        override fun onNullBinding(name: ComponentName) { ready.complete(null) }
        override fun onBindingDied(name: ComponentName) {
            ready.complete(null)
            release(token)
        }

        fun unbind() {
            ready.complete(null)
            death?.let { runCatching { service?.unlinkToDeath(it, 0) } }
            if (bound) runCatching { app.unbindService(this) }
        }
    }

    private fun notificationsAllowed(app: Context): Boolean {
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(DirectSessionService.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    suspend fun prepare(app: Context, token: String): IBinder? {
        currentCoroutineContext().ensureActive()
        val binding = Binding(app, token)
        link.getAndSet(binding)?.unbind()
        ongoing.value = false
        try {
            binding.bound = app.bindService(binding.intent, binding, Context.BIND_AUTO_CREATE)
            val host = if (binding.bound) withTimeoutOrNull(3_000) { binding.ready.await() } else null
            if (host != null) {
                currentCoroutineContext().ensureActive()
                val live = host.current()
                if (live != null || notificationsAllowed(app)) {
                    val pid = host.ownerPid()
                    val owner = RootServiceBootstrapRegistry.Owner(host.asBinder(), pid)
                    if (pid > 0 && RootServiceBootstrapRegistry.setOwner(token, owner)) {
                        binding.owner = host
                        binding.pid = pid
                        return live?.takeIf { it.pingBinder() }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // No second process or notifications available: fall back to the app lifetime.
        } finally {
            if (binding.owner == null) release(token)
            if (link.get() !== binding) binding.unbind()
        }
        return null
    }

    fun connected(token: String, binder: IBinder) {
        val binding = link.get()?.takeIf { it.token == token } ?: return
        val host = binding.owner ?: return
        check(host.hold(binder, client)) { "Session owner is no longer available" }
        binding.service = binder
        val death = IBinder.DeathRecipient { release(token) }
        binding.death = death
        binder.linkToDeath(death, 0)
        if (host.isVisible) ongoing.value = true else promote()
    }

    fun ownerPid(binder: IBinder): Int =
        link.get()?.takeIf { it.service === binder }?.pid ?: Process.myPid()

    // Called again when returning from system settings. Some systems decline promotion while
    // the notification reply is being processed and grant it when the activity is visible.
    fun promote() {
        val binding = link.get() ?: return
        if (ongoing.value || binding.service?.isBinderAlive != true) return
        if (!notificationsAllowed(binding.app)) return
        if (runCatching { binding.app.startForegroundService(binding.intent) }.getOrNull() != null) {
            scope.launch {
                delay(600)
                val visible = runCatching { binding.owner?.isVisible == true }.getOrDefault(false)
                if (link.get() === binding) ongoing.value = visible
            }
        }
    }

    fun release(token: String) {
        val binding = link.get()?.takeIf { it.token == token } ?: return
        if (link.compareAndSet(binding, null)) {
            ongoing.value = false
            binding.unbind()
        }
    }
}
