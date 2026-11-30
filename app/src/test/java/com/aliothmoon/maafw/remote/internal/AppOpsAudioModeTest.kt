package com.aliothmoon.maafw.remote.internal

import android.app.AppOpsManager
import org.junit.Assert.assertEquals
import org.junit.Test

class AppOpsAudioModeTest {
    @Test
    fun `parses audio modes from appops command output`() {
        val modes = mapOf(
            "allow" to AppOpsManager.MODE_ALLOWED,
            "ignore" to AppOpsManager.MODE_IGNORED,
            "deny" to AppOpsManager.MODE_ERRORED,
            "default" to AppOpsManager.MODE_DEFAULT,
            "foreground" to AppOpsManager.MODE_FOREGROUND,
        )
        for ((name, value) in modes) {
            assertEquals(value, AppOpsHelper.parsePlayAudioMode("  PLAY_AUDIO: $name; time=+10s\n"))
        }
    }

    @Test
    fun `unset operation uses system default`() {
        assertEquals(AppOpsManager.MODE_DEFAULT, AppOpsHelper.parsePlayAudioMode("No operations.\n"))
    }

    @Test
    fun `command errors and other operations cannot appear as a successful audio state`() {
        assertEquals(-1, AppOpsHelper.parsePlayAudioMode(null))
        assertEquals(-1, AppOpsHelper.parsePlayAudioMode(""))
        assertEquals(-1, AppOpsHelper.parsePlayAudioMode("Error: No UID for package com.tencent.KiHan"))
        assertEquals(-1, AppOpsHelper.parsePlayAudioMode("RECORD_AUDIO: allow"))
    }
}
