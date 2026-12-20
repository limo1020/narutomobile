package com.aliothmoon.maafw.privileged.direct

import java.net.InetAddress
import java.net.ServerSocket
import org.junit.Assert.*
import org.junit.Test

class PairingFlowTest {
    @Test fun verifiesTheRunningNativeServiceBeforePublishingSuccess() {
        assertTrue(directBridgeReady("bridge=LibBridge uid=2000 pid=3210 pi=unset"))
        for (report in listOf(null, "", "bridge=not loaded uid=2000 pid=40 pi=unset",
            "bridge=LibBridge uid=0 pid=40", "bridge=LibBridge uid=20001 pid=40", "bridge=LibBridge")) {
            assertFalse(directBridgeReady(report))
        }
        assertNull(DirectResult.BridgeMissing.retryStage(PairingStage.Code))
    }

    @Test fun onlyCompletedPairingChangesTheSavedKeyVersion() {
        assertEquals(DirectStatus(), restoredStatus("v2:0"))
        assertEquals(DirectStatus(), restoredStatus("broken"))
        for (port in listOf(null, 32651)) {
            for (legacy in listOf(true, false)) {
                val saved = recordText(port, legacy)
                assertEquals(DirectStatus(true, port, legacy = legacy), restoredStatus(saved))
            }
        }
        assertTrue(restoredStatus("34357").legacy)
        assertFalse(restoredStatus("v2:paired").legacy)
    }

    @Test fun codePreservesLeadingZerosAndNeverAppearsInToString() {
        val input = checkNotNull(parseReply(PairingStage.Code, " 009876 "))
        assertEquals("009876", input.code)
        assertNull(input.connectPort)
        assertNull(input.pairPort)
        assertFalse(input.toString().contains(input.code))
    }

    @Test fun oneReplyCanSupplyAnOptionalPort() {
        for (gap in listOf(" ", "   ", "　", "：", ":", "，")) {
            val input = checkNotNull(parseReply(PairingStage.Code, "000012" + gap + "36651"))
            assertEquals("000012", input.code)
            assertEquals(36651, input.pairPort)
            assertNull(input.connectPort)
        }
    }

    @Test fun rejectsAnythingExceptTheCurrentStagesFields() {
        for (value in listOf(null, "", "0", "12345", "1234567", "１２３４５６", "123456 0",
            "123456 1023", "123456 65536", "123456 5000 5001", "123456 10.0.0.2:5037",
            "123456\n5000", "123456 " + "9".repeat(40), "123456 33333;")) {
            assertNull(parseReply(PairingStage.Code, value))
        }
        assertNull(parseReply(PairingStage.CodeWithPort, "000012"))
        val response = checkNotNull(parseReply(PairingStage.CodeWithPort, "000012 34567"))
        assertEquals(34567, response.pairPort)
    }

    @Test fun connectionStepCannotStartAnotherPairing() {
        for (value in listOf("123456", "123456 5000", "10.0.0.1:5000", "1023", "65536")) {
            assertNull(parseReply(PairingStage.ConnectionPort, value))
        }
        val response = checkNotNull(parseReply(PairingStage.ConnectionPort, " 65535 "))
        assertEquals("", response.code)
        assertEquals(65535, response.connectPort)
        assertNull(response.pairPort)
    }

    @Test fun noInputWhileInactiveOrBusy() {
        for (stage in PairingStage.entries.filterNot { it.acceptsInput }) {
            assertNull(parseReply(stage, "000001"))
            assertNull(parseReply(stage, "5555"))
        }
        assertFalse(PairingStage.Expired.active)
        assertFalse(PairingStage.Blocked.active)
        assertFalse(PairingStage.Failed.active)
        assertTrue(PairingStage.Connecting.active)
    }

    @Test fun validRetryAlwaysRequiresAnExplicitNewReply() {
        val code = PairingStage.Code
        assertEquals(PairingStage.CodeWithPort, DirectResult.PairPortMissing.retryStage(code))
        assertEquals(PairingStage.CodeWithPort, DirectResult.PairFailed.retryStage(PairingStage.CodeWithPort))
        assertEquals(code, DirectResult.PairClosed.retryStage(code))
        assertEquals(PairingStage.ConnectionPort, DirectResult.ConnectPortMissing.retryStage(code))
        assertEquals(PairingStage.ConnectionPort, DirectResult.ConnectionFailed.retryStage(code))
        assertNull(DirectResult.Connected.retryStage(code))
        assertNull(DirectResult.Cancelled.retryStage(code))
        assertNull(DirectResult.Unsupported.retryStage(code))
    }

    @Test fun rejectsNonDeviceAddressesAndInvalidTargetsWithoutOpeningSockets() {
        for (address in listOf("0.0.0.0", "::", "224.0.0.251", "ff02::fb", "192.0.2.179")) {
            assertFalse(InetAddress.getByName(address).isOnDevice())
        }
        assertTrue(InetAddress.getByName("127.0.0.1").isOnDevice())
        assertTrue(InetAddress.getByName("::1").isOnDevice())
        for (port in listOf(-1, 0, 1023, 65536)) {
            assertThrows(IllegalArgumentException::class.java) { LocalEndpoint(port) }
        }
    }

    @Test fun protocolFailureIsNotRetriedAsAnotherConnectionAttempt() {
        val address = InetAddress.getByName("127.0.0.1")
        var count = 0
        ServerSocket(0, 1, address).use { server ->
            assertThrows(IllegalStateException::class.java) {
                localConnection(listOf(address, address), server.localPort) {
                    count++
                    check(it.isLocalPeer())
                    error("exchange rejected")
                }
            }
        }
        assertEquals(1, count)
    }
}
