package com.aliothmoon.maafw.privileged.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectRecoveryTest {
    @Test fun permissionLeftAfterOfflineDisableOnlyOffersRemoval() {
        val leftover = restoredRecovery(consented = false, permitted = true)
        assertFalse(leftover.enabled)
        assertTrue(leftover.unusedPermission)
        assertTrue(leftover.notice != null)
        assertEquals(RecoveryStatus(), restoredRecovery(false, false))
        assertFalse(restoredRecovery(true, false).enabled)
        assertTrue(restoredRecovery(true, true).enabled)
        assertFalse(restoredRecovery(true, true).unusedPermission)
    }

    @Test fun anExplicitTapAndLocalConsentAndAPairingAreAllRequired() {
        for (bits in 0..15) {
            assertEquals(
                "mask $bits", bits == 7,
                shouldRecover(
                    userTap = bits and 1 != 0, consent = bits and 2 != 0,
                    paired = bits and 4 != 0, connectingManually = bits and 8 != 0,
                ),
            )
        }
        assertFalse(RecoveryStatus().enabled)
    }

    @Test fun revocationAndDevicePolicyOverrideConnectivity() {
        for (onWifi in listOf(true, false)) {
            for (restricted in listOf(true, false)) {
                assertEquals(RecoveryAction.PermissionMissing, recoveryAction(false, restricted, onWifi))
            }
            assertEquals(RecoveryAction.Restricted, recoveryAction(true, true, onWifi))
        }
        assertEquals(RecoveryAction.NeedWifi, recoveryAction(true, false, false))
        assertEquals(RecoveryAction.OpenWireless, recoveryAction(true, false, true))
    }

    @Test fun recoveryFailuresNeverPromptForAnotherCode() {
        val errors = listOf(DirectResult.PermissionMissing, DirectResult.WifiMissing,
            DirectResult.Restricted, DirectResult.RecoveryTimeout)
        assertEquals(errors.size, errors.map { it.error }.toSet().size)
        errors.forEach {
            assertTrue(it.error != null)
            assertNull(it.retryStage(PairingStage.Code))
            assertNull(it.retryStage(PairingStage.ConnectionPort))
        }
    }

    @Test fun savedPairingIsNotARecoveryOptIn() {
        for (record in listOf("paired", "38540", "v2:paired", "v2:38540")) {
            val saved = restoredStatus(record)
            assertTrue(saved.paired)
            assertFalse(shouldRecover(true, RecoveryStatus().enabled, saved.paired, false))
            assertEquals(record, recordText(saved.port, saved.legacy))
        }
    }
}
