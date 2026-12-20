package com.aliothmoon.maafw.root

import android.os.Binder
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

/** 按 token 认领回投的 binder；抽成接口便于连接器测试注入 */
interface BootstrapRegistry {
    fun register(token: String): CompletableDeferred<IBinder>

    fun unregister(token: String)
}

object RootServiceBootstrapRegistry : BootstrapRegistry {

    const val AUTHORITY_SUFFIX = ".root.bootstrap"
    const val METHOD_ATTACH_REMOTE_SERVICE = "attachRemoteService"
    const val KEY_TOKEN = "token"
    const val KEY_SERVICE_BINDER = "service_binder"
    const val KEY_APP_BINDER = "app_binder"
    const val KEY_APP_PID = "app_pid"

    internal data class Owner(val binder: IBinder, val pid: Int)
    private class Request(val result: CompletableDeferred<IBinder>) {
        @Volatile var owner: Owner? = null
    }
    private val pendingBinders = ConcurrentHashMap<String, Request>()
    private val appLifecycleBinder = Binder()

    override fun register(token: String): CompletableDeferred<IBinder> {
        return CompletableDeferred<IBinder>().also { pendingBinders[token] = Request(it) }
    }

    override fun unregister(token: String) {
        pendingBinders.remove(token)?.result?.cancel()
    }

    // Only the current on-device launch can opt into the app's foreground session.
    internal fun setOwner(token: String, owner: Owner): Boolean {
        val request = pendingBinders[token] ?: return false
        request.owner = owner
        return true
    }

    internal fun attach(token: String, binder: IBinder): Owner? {
        val request = pendingBinders.remove(token) ?: return null
        if (!request.result.complete(binder)) return null
        return request.owner ?: Owner(appLifecycleBinder, android.os.Process.myPid())
    }
}
