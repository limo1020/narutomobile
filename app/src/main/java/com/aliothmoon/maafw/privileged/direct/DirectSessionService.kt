package com.aliothmoon.maafw.privileged.direct

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import androidx.annotation.RequiresApi
import com.aliothmoon.maafw.IDirectSession
import com.aliothmoon.maafw.RemoteService
import com.aliothmoon.maafw.ui.notification.directSessionNotification

/**
 * A normal, user-visible foreground service in the application's UID. It holds an existing
 * connection across UI process recreation. It has neither keys nor a way to launch a server.
 * Stopping the app, losing the server or manually disconnecting ends this session.
 */
@RequiresApi(31)
internal class DirectSessionService : Service() {
    companion object {
        const val CHANNEL = "man.direct.session"
        const val NOTIFICATION = 1008
        const val DISCONNECT = "man.direct.DISCONNECT"
    }

    private val main = Handler(Looper.getMainLooper())
    private val guard = Any()
    @Volatile private var visible = false
    private var current: IBinder? = null
    private var ui: IBinder? = null
    private var closing = false
    private var remoteDeath: IBinder.DeathRecipient? = null
    private var uiDeath: IBinder.DeathRecipient? = null
    private val endpoint = object : IDirectSession.Stub() {
        private fun checkCaller() = check(Binder.getCallingUid() == Process.myUid())

        override fun ownerPid(): Int {
            checkCaller()
            return Process.myPid()
        }

        override fun isVisible(): Boolean {
            checkCaller()
            return visible
        }

        override fun current(): IBinder? {
            checkCaller()
            return synchronized(guard) { current?.takeIf { !closing && it.isBinderAlive } }
        }

        override fun hold(service: IBinder, client: IBinder): Boolean {
            checkCaller()
            return synchronized(guard) {
                if (closing || !service.isBinderAlive || !client.isBinderAlive) return false
                if (current != null && current !== service) return false
                val died = IBinder.DeathRecipient { main.post { finishSession(service) } }
                val left = IBinder.DeathRecipient { uiGone(client, service) }
                try {
                    service.linkToDeath(died, 0)
                    client.linkToDeath(left, 0)
                } catch (_: Exception) {
                    runCatching { service.unlinkToDeath(died, 0) }
                    return false
                }
                unlinkLocked()
                current = service
                remoteDeath = died
                ui = client
                uiDeath = left
                true
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = endpoint

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val binder = synchronized(guard) { current }
        if (intent?.action == DISCONNECT) {
            if (binder != null) disconnectWhenIdle(binder) else stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION, directSessionNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            visible = true
        } catch (_: RuntimeException) {
            // A vendor can refuse promotion. A bound session can still serve the open app.
            visible = false
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (binder == null || !binder.isBinderAlive) finishSession(binder)
        return START_NOT_STICKY
    }

    private fun disconnectWhenIdle(binder: IBinder) {
        Thread({
            val running = runCatching { RemoteService.Stub.asInterface(binder).isRunning }.getOrDefault(true)
            main.post {
                if (synchronized(guard) { current !== binder || closing }) return@post
                if (!running || !binder.isBinderAlive) finishSession(binder)
                else if (visible) {
                    runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION, directSessionNotification(true)) }
                }
            }
        }, "man-session-disconnect").start()
    }

    private fun uiGone(client: IBinder, binder: IBinder) {
        // Never leave an automated run unattended after a crash of its controller.
        if (synchronized(guard) { ui !== client || closing }) return
        val active = runCatching { RemoteService.Stub.asInterface(binder).isRunning }.getOrDefault(true)
        main.post {
            if (synchronized(guard) { ui === client && current === binder } && (active || !visible)) {
                finishSession(binder)
            }
        }
    }

    private fun unlinkLocked() {
        remoteDeath?.let { runCatching { current?.unlinkToDeath(it, 0) } }
        uiDeath?.let { runCatching { ui?.unlinkToDeath(it, 0) } }
        remoteDeath = null
        uiDeath = null
    }

    private fun finishSession(expected: IBinder?) {
        synchronized(guard) {
            if (current !== expected || closing) return
            closing = true
            unlinkLocked()
            current = null
            ui = null
        }
        if (expected?.isBinderAlive == true) runCatching { RemoteService.Stub.asInterface(expected).destroy() }
        visible = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        finishSession(synchronized(guard) { current })
        super.onDestroy()
    }
}
