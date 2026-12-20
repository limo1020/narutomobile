package com.aliothmoon.maafw.remote.internal

import com.aliothmoon.maafw.bridge.NativeBridgeLib
import com.aliothmoon.maafw.constant.PreviewFrameRates

/** Only the preview sink has a quiet rate. Neither virtual display nor the capture cache
 * passes through this policy. The existing stale-frame check supplies the time base. */
internal class PreviewPacer(private val now: () -> Long, private val renderAt: (Int) -> Unit) {
    private var eligible = false
    private var attached = false
    private var quiet = false
    private var lastAction = 0L

    @Synchronized fun task(adaptive: Boolean, entry: String) {
        eligible = adaptive && entry != "stronghold" && entry != "sky_ground"
        wake()
    }

    @Synchronized fun surface(visible: Boolean) {
        attached = visible
        wake()
    }

    @Synchronized fun interaction() {
        if (eligible && attached) wake()
    }

    @Synchronized fun tick() {
        if (eligible && attached && !quiet && now() - lastAction >= 4_000L) {
            quiet = true
            renderAt(8)
        }
    }

    private fun wake() {
        if (eligible && attached) lastAction = now()
        if (quiet) {
            quiet = false
            renderAt(PreviewFrameRates.LOW_POWER)
        }
    }
}

object AdaptivePreview {
    private val pacer = PreviewPacer({ System.nanoTime() / 1_000_000L }) {
        NativeBridgeLib.setPreviewFrameRate(it)
    }
    fun task(enabled: Boolean, entry: String) = pacer.task(enabled, entry)
    fun surface(attached: Boolean) = pacer.surface(attached)
    @JvmStatic fun interaction() = pacer.interaction()
    fun tick() = pacer.tick()
}
