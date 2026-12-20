package com.aliothmoon.maafw.remote.internal

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.view.Surface
import com.aliothmoon.maafw.bridge.NativeBridgeLib
import com.aliothmoon.maafw.constant.AndroidVersions
import com.aliothmoon.maafw.constant.DefaultDisplayConfig
import com.aliothmoon.maafw.constant.PreviewFrameRates
import com.aliothmoon.maafw.constant.DefaultDisplayConfig.VD_NAME
import com.aliothmoon.maafw.third.Ln
import com.aliothmoon.maafw.third.wrappers.ServiceManager
import com.aliothmoon.maafw.third.wrappers.WindowManager
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference


object VirtualDisplayManager {

    private const val STATE_IDLE = 0
    private const val STATE_CAPTURING = 1

    private const val VIRTUAL_DISPLAY_FLAG_PUBLIC: Int = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
    private const val VIRTUAL_DISPLAY_FLAG_PRESENTATION: Int =
        DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
    private const val VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY: Int =
        DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
    private const val VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH: Int = 1 shl 6
    private const val VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT: Int = 1 shl 7
    private const val VIRTUAL_DISPLAY_FLAG_DESTROY_CONTENT_ON_REMOVAL: Int = 1 shl 8
    private const val VIRTUAL_DISPLAY_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS: Int = 1 shl 9
    private const val VIRTUAL_DISPLAY_FLAG_TRUSTED: Int = 1 shl 10
    private const val VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP: Int = 1 shl 11
    private const val VIRTUAL_DISPLAY_FLAG_ALWAYS_UNLOCKED: Int = 1 shl 12
    private const val VIRTUAL_DISPLAY_FLAG_TOUCH_FEEDBACK_DISABLED: Int = 1 shl 13
    private const val VIRTUAL_DISPLAY_FLAG_OWN_FOCUS: Int = 1 shl 14
    private const val VIRTUAL_DISPLAY_FLAG_DEVICE_DISPLAY_GROUP: Int = 1 shl 15
    private const val VIRTUAL_DISPLAY_FLAG_STEAL_TOP_FOCUS_DISABLED: Int = 1 shl 16

    private const val VD_SYSTEM_DECORATIONS = false
    private const val VD_DESTROY_CONTENT = true

    const val DISPLAY_NONE = -1

    data class DisplayConfig(
        val width: Int = DefaultDisplayConfig.WIDTH,
        val height: Int = DefaultDisplayConfig.HEIGHT,
        val dpi: Int = DefaultDisplayConfig.DPI,
        val refreshRate: Float = PreviewFrameRates.DEFAULT.toFloat(),
    )

    private val state = AtomicInteger(STATE_IDLE)
    private val config = AtomicReference(DisplayConfig())
    private val displayId = AtomicInteger(DISPLAY_NONE)
    private val virtualDisplay = AtomicReference<VirtualDisplay?>()
    private val appliedConfig = AtomicReference<DisplayConfig?>(null)

    private val monitorSurface = AtomicReference<Surface?>()

    fun setMonitorSurface(surface: Surface?) {
        if (surface == null) setManualInputEnabled(false)
        val old = monitorSurface.getAndSet(surface)
        if (old != null && old != surface) {
            old.release()
            Ln.i("Old monitor surface released")
        }
        Ln.i("setMonitorSurface: old=${old != null}, new=${surface != null}")
    }

    /** 手动触摸时将键盘显示在虚拟屏内，任务重新启动或预览关闭时收起。 */
    fun setManualInputEnabled(enabled: Boolean) {
        val vdId = displayId.get()
        if (vdId == DISPLAY_NONE || Build.VERSION.SDK_INT < AndroidVersions.API_31_ANDROID_12) return
        val policy = if (enabled) {
            WindowManager.DISPLAY_IME_POLICY_LOCAL
        } else {
            WindowManager.DISPLAY_IME_POLICY_HIDE
        }
        runCatching {
            val wm = ServiceManager.getWindowManager()
            if (wm.getDisplayImePolicy(vdId) != policy) {
                wm.setDisplayImePolicy(vdId, policy)
                Ln.i("Virtual display input method policy: display=$vdId, policy=$policy")
            }
        }.onFailure { e -> Ln.w("Could not update virtual display input method policy: ${e.message}") }
    }

    fun start(): Int {
        setManualInputEnabled(false)
        if (!state.compareAndSet(STATE_IDLE, STATE_CAPTURING)) {
            if (appliedConfig.get() != config.get()) {
                Ln.i("Display configuration changed, recreating the virtual display")
                restart()
            }
            return displayId.get()
        }
        return startInternal()
    }

    fun stop() {
        if (!state.compareAndSet(STATE_CAPTURING, STATE_IDLE)) {
            return
        }
        releaseResources()
        monitorSurface.getAndSet(null)?.release()
        Ln.i("VirtualDisplayManager stopped")
    }

    fun restart() {
        if (state.get() != STATE_CAPTURING) {
            return
        }
        releaseResources()
        startInternal()
    }

    fun setResolution(width: Int, height: Int, dpi: Int = config.get().dpi) {
        val newConfig = config.get().copy(width = width, height = height, dpi = dpi)
        val oldConfig = config.getAndSet(newConfig)
        if (state.get() == STATE_CAPTURING && oldConfig != newConfig) {
            Ln.i("Resolution changed: ${oldConfig.width}x${oldConfig.height} -> ${width}x${height}, restart")
            restart()
        }
    }

    fun getDisplayId(): Int = displayId.get()

    fun hasActiveTaskDisplay(): Boolean {
        val vd = virtualDisplay.get() ?: return false
        val display = vd.display
        return state.get() == STATE_CAPTURING && display.isValid && display.displayId > 0 &&
            display.displayId == displayId.get() && display.state == android.view.Display.STATE_ON
    }

    /** 每轮启动前设置；等 start() 应用，避免单独改帧率就打断正在运行的游戏。 */
    fun setRefreshRate(framesPerSecond: Int) {
        val rate = PreviewFrameRates.normalize(framesPerSecond).toFloat()
        config.updateAndGet { it.copy(refreshRate = rate) }
    }

    /** 帧缓冲与触摸坐标空间都按它算，交给 native controller 的 screen_resolution 必须与之一致 */
    fun getConfig(): DisplayConfig = config.get()

    private fun startInternal(): Int {
        try {
            val cfg = config.get()
            val surface = NativeBridgeLib.setupNativeCapturer(cfg.width, cfg.height)
            createVirtualDisplay(surface, cfg)

            Ln.i("VirtualDisplayManager started, displayId=${displayId.get()}")
            return displayId.get()
        } catch (e: Exception) {
            Ln.e("VirtualDisplayManager start failed", e)
            state.set(STATE_IDLE)
            return DISPLAY_NONE
        }
    }

    private fun releaseResources() {
        virtualDisplay.getAndSet(null)?.release()
        NativeBridgeLib.releaseNativeCapturer()
        displayId.set(DISPLAY_NONE)
        appliedConfig.set(null)
    }

    private fun createVirtualDisplay(surface: Surface, cfg: DisplayConfig) {
        val flags = buildDisplayFlags()
        val wm = ServiceManager.getWindowManager()
        val physicalRotation = runCatching { wm.rotation }.getOrDefault(-1)
        Ln.i("Physical display rotation: $physicalRotation")

        val vd = ServiceManager.getDisplayManager()
            .createNewVirtualDisplay(
                VD_NAME,
                cfg.width,
                cfg.height,
                cfg.dpi,
                surface,
                flags,
                cfg.refreshRate
            )
        virtualDisplay.set(vd)
        appliedConfig.set(cfg)
        val vdId = vd.display.displayId
        displayId.set(vdId)

        val d = vd.display
        Ln.i(
            "VD created: id=$vdId" +
            ", configured=${cfg.width}x${cfg.height}" +
            ", actual=${d.width}x${d.height}" +
            ", rotation=${d.rotation}" +
            ", requestedRefreshRate=${cfg.refreshRate}" +
            ", actualRefreshRate=${d.refreshRate}" +
            ", flags=0x${flags.toString(16)}"
        )
        if (d.refreshRate > cfg.refreshRate + 1f) {
            Ln.w(
                "Virtual display refresh rate is ${d.refreshRate} Hz, requested ${cfg.refreshRate} Hz" +
                    " (Android API ${Build.VERSION.SDK_INT}, refresh rate requests require API 34+)"
            )
        }

        // 自动任务初始隐藏键盘；手动触摸预览时再改为在虚拟屏内显示。
        if (Build.VERSION.SDK_INT >= AndroidVersions.API_31_ANDROID_12) {
            runCatching { wm.setDisplayImePolicy(vdId, WindowManager.DISPLAY_IME_POLICY_HIDE) }
                .onFailure { e -> Ln.w("setDisplayImePolicy(HIDE) failed: ${e.message}") }
        }

        if (d.rotation != Surface.ROTATION_0) {
            // 所有旋转非零的情况都先尝试 freezeRotation
            runCatching {
                wm.freezeRotation(vdId, Surface.ROTATION_0)
                Ln.i("freezeRotation done, post-freeze rotation=${vd.display.rotation}")
            }.onFailure { e -> Ln.w("freezeRotation failed: ${e.message}") }

            if (physicalRotation == Surface.ROTATION_0) {
                // 物理屏处于自然方向（rotation=0）而 VD 却有旋转角，
                // 这是横屏原生设备如AYN Odin2的典型特征：
                // 此类设备的定制 ROM 对二级显示调 freezeRotation 无效，
                // 额外调 setForcedDisplaySize 强制 VD 向内部 app 上报横屏尺寸。
                Ln.w(
                    "Landscape-native device detected (physRot=0, vdRot=${d.rotation}), " +
                    "applying setForcedDisplaySize"
                )
                runCatching {
                    wm.setForcedDisplaySize(vdId, cfg.width, cfg.height)
                    Ln.i("setForcedDisplaySize(${cfg.width}x${cfg.height}) applied")
                }.onFailure { e -> Ln.w("setForcedDisplaySize failed: ${e.message}") }
            }
        }
    }

    private fun buildDisplayFlags(): Int {
        var flags = (VIRTUAL_DISPLAY_FLAG_PUBLIC
                or VIRTUAL_DISPLAY_FLAG_PRESENTATION
                or VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                or VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH)

        if (VD_DESTROY_CONTENT) {
            flags = flags or VIRTUAL_DISPLAY_FLAG_DESTROY_CONTENT_ON_REMOVAL
        }
        if (VD_SYSTEM_DECORATIONS) {
            flags = flags or VIRTUAL_DISPLAY_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS
        }
        if (Build.VERSION.SDK_INT >= AndroidVersions.API_33_ANDROID_13) {
            flags = flags or (VIRTUAL_DISPLAY_FLAG_TRUSTED
                    or VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP
                    or VIRTUAL_DISPLAY_FLAG_ALWAYS_UNLOCKED
                    or VIRTUAL_DISPLAY_FLAG_TOUCH_FEEDBACK_DISABLED)
            if (Build.VERSION.SDK_INT >= AndroidVersions.API_34_ANDROID_14) {
                flags = flags or (VIRTUAL_DISPLAY_FLAG_OWN_FOCUS
                        or VIRTUAL_DISPLAY_FLAG_DEVICE_DISPLAY_GROUP
                        or VIRTUAL_DISPLAY_FLAG_STEAL_TOP_FOCUS_DISABLED)
            }
        }
        return flags
    }
}
