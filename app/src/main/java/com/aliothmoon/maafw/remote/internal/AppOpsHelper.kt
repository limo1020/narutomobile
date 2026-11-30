package com.aliothmoon.maafw.remote.internal

import android.app.AppOpsManager
import com.aliothmoon.maafw.third.Ln
import java.util.concurrent.TimeUnit


object AppOpsHelper {
    private const val TAG = "AppOpsHelper"

    private const val OP_PLAY_AUDIO = 28

    /** 读取当前生效 mode；读取失败返回 -1 */
    fun checkPlayAudioMode(packageName: String, uid: Int): Int {
        if (!validTarget(packageName, uid)) return -1
        return runCatching {
            RemoteUtils.appOpsService.checkOperation(OP_PLAY_AUDIO, uid, packageName)
        }.getOrElse {
            Ln.w("$TAG: checkOperation failed for $packageName: ${it.message}")
            val output = runAppOps("get", "--user", (uid / 100000).toString(), packageName, "PLAY_AUDIO")
            parsePlayAudioMode(output)
        }
    }

    /** 设置 PLAY_AUDIO mode 并校验实际生效 */
    fun setPlayAudioMode(packageName: String, uid: Int, mode: Int): Boolean {
        if (!validTarget(packageName, uid)) return false
        val argument = when (mode) {
            AppOpsManager.MODE_ALLOWED -> "allow"
            AppOpsManager.MODE_IGNORED -> "ignore"
            AppOpsManager.MODE_ERRORED -> "deny"
            AppOpsManager.MODE_DEFAULT -> "default"
            AppOpsManager.MODE_FOREGROUND -> "foreground"
            else -> return false
        }
        runCatching {
            RemoteUtils.appOpsService.setMode(OP_PLAY_AUDIO, uid, packageName, mode)
        }.onFailure {
            Ln.w("$TAG: setMode via binder failed for $packageName: ${it.message}")
        }
        if (matchesPlayAudioMode(checkPlayAudioMode(packageName, uid), mode)) return true
        runAppOps("set", "--user", (uid / 100000).toString(), packageName, "PLAY_AUDIO", argument)
        return matchesPlayAudioMode(checkPlayAudioMode(packageName, uid), mode)
    }

    private fun validTarget(packageName: String, uid: Int): Boolean =
        uid >= 0 && packageName.matches(Regex("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+"))

    private fun runAppOps(vararg arguments: String): String? = runCatching {
        val process = ProcessBuilder(listOf("cmd", "appops") + arguments)
            .redirectErrorStream(true)
            .start()
        try {
            if (!process.waitFor(1500, TimeUnit.MILLISECONDS)) {
                Ln.w("$TAG: appops ${arguments.first()} timed out")
                return@runCatching null
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            if (process.exitValue() == 0) output else {
                Ln.w("$TAG: appops failed: $output")
                null
            }
        } finally {
            process.destroy()
        }
    }.getOrElse {
        Ln.w("$TAG: appops command failed: ${it.message}")
        null
    }

    internal fun parsePlayAudioMode(output: String?): Int {
        if (output == null) return -1
        val value = Regex("(?m)^\\s*PLAY_AUDIO:\\s*(allow|ignore|deny|default|foreground)\\b")
            .find(output)?.groupValues?.get(1)
        return when (value) {
            "allow" -> AppOpsManager.MODE_ALLOWED
            "ignore" -> AppOpsManager.MODE_IGNORED
            "deny" -> AppOpsManager.MODE_ERRORED
            "default" -> AppOpsManager.MODE_DEFAULT
            "foreground" -> AppOpsManager.MODE_FOREGROUND
            else -> if (output.trim() == "No operations.") AppOpsManager.MODE_DEFAULT else -1
        }
    }

    private fun matchesPlayAudioMode(actual: Int, requested: Int): Boolean =
        actual == requested ||
            (requested == AppOpsManager.MODE_ALLOWED && actual == AppOpsManager.MODE_DEFAULT)

    /**
     * 将该包 AppOps 恢复为系统默认（`appops reset <package>`）。
     * 成功条件：PLAY_AUDIO 不再是 IGNORED；读不到 mode 时以 shell exitCode 为准。
     */
    fun resetPackage(packageName: String): Boolean {
        val exitCode = RemoteUtils.shellExec("appops reset $packageName")
        val uid = RemoteUtils.getAppUid(packageName)
        if (uid < 0) {
            Ln.w("$TAG: reset $packageName exit=$exitCode, cannot verify mode (no uid)")
            return exitCode == 0
        }
        val mode = checkPlayAudioMode(packageName, uid)
        if (mode < 0) {
            Ln.w("$TAG: reset $packageName exit=$exitCode, checkOperation failed")
            return exitCode == 0
        }
        val restored = isPlayAudioRestored(mode)
        if (restored) {
            Ln.i("$TAG: reset $packageName ok (mode=$mode, exit=$exitCode)")
        } else {
            Ln.w("$TAG: reset $packageName still muted (mode=$mode, exit=$exitCode)")
        }
        return restored
    }

    internal fun isPlayAudioRestored(mode: Int): Boolean =
        mode >= 0 && mode != AppOpsManager.MODE_IGNORED
}
