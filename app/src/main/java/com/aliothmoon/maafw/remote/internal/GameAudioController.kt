package com.aliothmoon.maafw.remote.internal

import android.app.AppOpsManager

/** 只修改火影忍者的 PLAY_AUDIO 权限，读取系统实际状态作为开关状态。 */
object GameAudioController {
    internal const val PACKAGE_NAME = "com.tencent.KiHan"

    /** 0 为有声，1 为静音，-1 为无法读取。 */
    fun muteState(): Int {
        val uid = RemoteUtils.getAppUid(PACKAGE_NAME)
        if (uid < 0) return -1
        return when (AppOpsHelper.checkPlayAudioMode(PACKAGE_NAME, uid)) {
            AppOpsManager.MODE_ALLOWED, AppOpsManager.MODE_DEFAULT -> 0
            AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> 1
            else -> -1
        }
    }

    fun setMuted(muted: Boolean): Boolean {
        val uid = RemoteUtils.getAppUid(PACKAGE_NAME)
        if (uid < 0) return false
        val mode = if (muted) AppOpsManager.MODE_IGNORED else AppOpsManager.MODE_ALLOWED
        return AppOpsHelper.setPlayAudioMode(PACKAGE_NAME, uid, mode)
    }
}
