package com.aliothmoon.maafw.service

import com.aliothmoon.maafw.domain.RunMode
import com.aliothmoon.maafw.runner.RunnerPhase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ScreenOffRunTest {
    @Test fun onlySelectedBackgroundExecutionsQualify() {
        for (phase in listOf(RunnerPhase.Preparing, RunnerPhase.Running)) {
            assertTrue(shouldKeepCpu(phase, RunMode.BACKGROUND, true))
            assertFalse(shouldKeepCpu(phase, RunMode.BACKGROUND, false))
            assertFalse(shouldKeepCpu(phase, RunMode.FOREGROUND, true))
        }
    }

    @Test fun physicalPanelCanSleepWhileTheVirtualGroupRemainsInteractive() {
        for (mode in listOf(android.view.Display.STATE_OFF, android.view.Display.STATE_DOZE,
                android.view.Display.STATE_DOZE_SUSPEND, android.view.Display.STATE_ON_SUSPEND)) {
            assertTrue(primaryPanelOff(true, mode))
        }
        assertFalse(primaryPanelOff(true, android.view.Display.STATE_ON))
        assertTrue(primaryPanelOff(false, android.view.Display.STATE_ON))
        assertFalse(primaryPanelOff(true, null))
        assertTrue(primaryPanelOff(false, null))
    }

    @Test fun stopOrCompletionNeverRenews() {
        assertFalse(shouldKeepCpu(RunnerPhase.Idle, RunMode.BACKGROUND, true))
        assertFalse(shouldKeepCpu(RunnerPhase.Stopping, RunMode.BACKGROUND, true))
    }

    @Test fun freshFrameStopsCheckingImmediately() = runTest {
        var calls = 0L
        assertEquals(true, checkTaskDisplay({ true }) { ++calls })
        assertEquals(2L, calls)
    }

    @Test fun aStaticOrSuspendedScreenProducesOnlyABoundedWarning() = runTest {
        for (value in listOf(0L, 11L, -1L, null)) {
            var calls = 0
            assertEquals(false, checkTaskDisplay({ true }) { calls++; value })
            assertEquals(3, calls)
        }
    }

    @Test fun transientlyMissingFramesMayRecover() = runTest {
        val sequence = listOf(-1L, 189L, 192L).iterator()
        assertEquals(true, checkTaskDisplay({ true }) { sequence.next() })
    }

    @Test fun wakingOrStoppingCancelsPendingDisplayChecks() = runTest {
        var enabled = false
        var calls = 0L
        assertNull(checkTaskDisplay({ enabled }) { ++calls })
        assertEquals(0L, calls)
        enabled = true
        assertNull(checkTaskDisplay({ enabled }) { enabled = false; ++calls })
        assertEquals(1L, calls)
    }

    @Test fun neverBlankAnUnlockedDeviceOrAnUnlockedSecureProfile() {
        assertFalse(lockConfirmed(showing = false, secure = false, deviceLocked = false))
        assertFalse(lockConfirmed(showing = false, secure = true, deviceLocked = true))
        assertFalse(lockConfirmed(showing = true, secure = true, deviceLocked = false))
        assertTrue(lockConfirmed(showing = true, secure = false, deviceLocked = false))
        assertTrue(lockConfirmed(showing = true, secure = true, deviceLocked = true))
    }

    @Test fun panelControlEndsOnStopSleepDisplayReturnOrUnlock() {
        val states = listOf(true, false)
        for (running in states) for (interactive in states) {
            for (off in states) for (locked in states) {
                assertEquals(listOf(running, interactive, off, locked).contains(false),
                    releasePanel(running, interactive, off, locked))
            }
        }
    }
}
