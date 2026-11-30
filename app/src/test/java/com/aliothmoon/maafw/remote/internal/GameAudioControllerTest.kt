package com.aliothmoon.maafw.remote.internal

import android.app.AppOpsManager
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GameAudioControllerTest {
    private val gamePackage = "com.tencent.KiHan"
    private val gameUid = 10234

    @Before
    fun setUp() {
        mockkObject(RemoteUtils, AppOpsHelper)
        every { RemoteUtils.getAppUid(gamePackage) } returns gameUid
    }

    @After
    fun tearDown() {
        unmockkObject(RemoteUtils, AppOpsHelper)
    }

    @Test
    fun `mute and restore only change the game audio operation`() {
        every { AppOpsHelper.setPlayAudioMode(gamePackage, gameUid, any()) } returns true

        assertTrue(GameAudioController.setMuted(true))
        assertTrue(GameAudioController.setMuted(false))

        verify(exactly = 1) {
            AppOpsHelper.setPlayAudioMode(gamePackage, gameUid, AppOpsManager.MODE_IGNORED)
        }
        verify(exactly = 1) {
            AppOpsHelper.setPlayAudioMode(gamePackage, gameUid, AppOpsManager.MODE_ALLOWED)
        }
        verify(exactly = 0) { AppOpsHelper.resetPackage(any()) }
        verify(exactly = 0) { RemoteUtils.shellExec(any()) }
    }

    @Test
    fun `reported state comes from the current system audio mode`() {
        for (mode in listOf(AppOpsManager.MODE_ALLOWED, AppOpsManager.MODE_DEFAULT)) {
            every { AppOpsHelper.checkPlayAudioMode(gamePackage, gameUid) } returns mode
            assertEquals(0, GameAudioController.muteState())
        }
        for (mode in listOf(AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED)) {
            every { AppOpsHelper.checkPlayAudioMode(gamePackage, gameUid) } returns mode
            assertEquals(1, GameAudioController.muteState())
        }
        every { AppOpsHelper.checkPlayAudioMode(gamePackage, gameUid) } returns -1
        assertEquals(-1, GameAudioController.muteState())
    }

    @Test
    fun `missing game does not change permissions`() {
        every { RemoteUtils.getAppUid(gamePackage) } returns -1
        assertEquals(-1, GameAudioController.muteState())
        assertFalse(GameAudioController.setMuted(true))
        verify(exactly = 0) { AppOpsHelper.setPlayAudioMode(any(), any(), any()) }
    }

    @Test
    fun `rejected system change is returned to the caller`() {
        every { AppOpsHelper.setPlayAudioMode(gamePackage, gameUid, AppOpsManager.MODE_IGNORED) } returns false
        assertFalse(GameAudioController.setMuted(true))
    }
}
