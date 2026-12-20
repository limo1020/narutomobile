package com.aliothmoon.maafw.remote.internal

import android.os.Build
import com.aliothmoon.maafw.constant.AndroidVersions
import com.aliothmoon.maafw.constant.DefaultDisplayConfig
import com.aliothmoon.maafw.third.Ln
import com.aliothmoon.maafw.third.wrappers.DisplayControl
import com.aliothmoon.maafw.third.wrappers.ServiceManager
import com.aliothmoon.maafw.third.wrappers.SurfaceControl
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

object PowerController {
    private const val TAG = "PowerController"
    private const val USER_ACTIVITY_INTERVAL_MS = 4_000L

    // 不落盘：落盘的标记会被被杀的进程留下，下一个进程 destroy 时把用户自己关的屏强行点亮。
    // 进程被杀后面板由用户唤醒时系统恢复
    private val poweredOff = AtomicBoolean(false)

    // This short lease is only armed by a user action. Never persist panel state to disk.
    private var lockRequestedAt: Long? = null
    private var panelHeld = false

    @Synchronized
    fun lockForBackgroundRun(): Boolean {
        if (Build.VERSION.SDK_INT < 37 || panelHeld || !VirtualDisplayManager.hasActiveTaskDisplay()) return false
        val wm = ServiceManager.getWindowManager()
        if (wm.isKeyguardLocked != false || !wm.lockNow()) return false
        lockRequestedAt = android.os.SystemClock.elapsedRealtime()
        return true
    }

    @Synchronized
    fun setLockedPanelOff(off: Boolean): Boolean {
        val request = lockRequestedAt
        lockRequestedAt = null
        if (!off) {
            if (!panelHeld) return true
            panelHeld = false
            return ServiceManager.getDisplayManager().setLockedPanelOff(false)
        }
        if (request == null || android.os.SystemClock.elapsedRealtime() - request !in 0L..5_000L ||
            panelHeld || !VirtualDisplayManager.hasActiveTaskDisplay() ||
            ServiceManager.getWindowManager().isKeyguardLocked != true
        ) return false
        panelHeld = ServiceManager.getDisplayManager().setLockedPanelOff(true)
        return panelHeld
    }

    private val keepAliveDisplayId = AtomicInteger(DefaultDisplayConfig.DISPLAY_NONE)
    private val keepAliveRunning = AtomicBoolean(false)

    fun setDisplayPower(on: Boolean): Boolean {
        poweredOff.set(!on)
        return setDisplayPowerInternal(on)
    }

    private fun setDisplayPowerInternal(on: Boolean): Boolean {
        var applyToMultiPhysicalDisplays =
            Build.VERSION.SDK_INT >= AndroidVersions.API_29_ANDROID_10

        if (applyToMultiPhysicalDisplays
            && Build.VERSION.SDK_INT >= AndroidVersions.API_34_ANDROID_14 && Build.BRAND.equals(
                "honor",
                ignoreCase = true
            )
            && SurfaceControl.hasGetBuildInDisplayMethod()
        ) {
            applyToMultiPhysicalDisplays = false
        }

        val mode: Int =
            if (on) SurfaceControl.POWER_MODE_NORMAL else SurfaceControl.POWER_MODE_OFF
        if (applyToMultiPhysicalDisplays) {
            val useDisplayControl =
                Build.VERSION.SDK_INT >= AndroidVersions.API_34_ANDROID_14 && !SurfaceControl.hasGetPhysicalDisplayIdsMethod()

            val physicalDisplayIds =
                if (useDisplayControl) DisplayControl.getPhysicalDisplayIds() else SurfaceControl.getPhysicalDisplayIds()
            if (physicalDisplayIds == null) {
                Ln.e("Could not get physical display ids")
                return false
            }

            var allOk = true
            for (physicalDisplayId in physicalDisplayIds) {
                val binder = if (useDisplayControl) DisplayControl.getPhysicalDisplayToken(
                    physicalDisplayId
                ) else SurfaceControl.getPhysicalDisplayToken(physicalDisplayId)
                allOk = allOk and SurfaceControl.setDisplayPowerMode(binder, mode)
            }
            return allOk
        }

        val d = SurfaceControl.getBuiltInDisplay()
        if (d == null) {
            Ln.e("Could not get built-in display")
            return false
        }
        return SurfaceControl.setDisplayPowerMode(d, mode)
    }

    fun startUserActivityKeepAlive(displayId: Int) {
        keepAliveDisplayId.set(displayId)
        if (!keepAliveRunning.compareAndSet(false, true)) return
        Thread {
            Ln.i("$TAG: userActivity keep-alive started, displayId=$displayId")
            while (true) {
                val id = keepAliveDisplayId.get()
                if (id == DefaultDisplayConfig.DISPLAY_NONE) break
                try {
                    Thread.sleep(USER_ACTIVITY_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    break
                }
                val currentId = keepAliveDisplayId.get()
                if (currentId == DefaultDisplayConfig.DISPLAY_NONE) break
                runCatching { ServiceManager.getPowerManager().userActivity(currentId) }
                    .onFailure { Ln.e("$TAG: userActivity failed", it) }
            }
            keepAliveRunning.set(false)
            Ln.i("$TAG: userActivity keep-alive stopped")
        }.apply {
            name = "power-user-activity-keepalive"
            isDaemon = true
        }.start()
    }

    fun stopUserActivityKeepAlive() {
        setLockedPanelOff(false)
        keepAliveDisplayId.set(DefaultDisplayConfig.DISPLAY_NONE)
    }

    fun destroy() {
        stopUserActivityKeepAlive()
        if (poweredOff.get()) {
            Ln.i("$TAG: Emergency recovering screen power...")
            runCatching {
                setDisplayPower(true)
            }.onFailure {
                Ln.e("$TAG: Failed to recover screen power: ${it.message}")
            }
        }
    }
}