package com.aliothmoon.maafw.remote

import com.aliothmoon.maafw.maa.MaaAgentClientLibrary
import com.sun.jna.Pointer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentConnectTest {
    private val client = Pointer(1)
    private val lib = mockk<MaaAgentClientLibrary>(relaxed = true)
    private val session = mockk<AgentSession>(relaxed = true)

    private fun await(timeout: Long = 1_000, stopped: () -> Boolean = { false }) =
        awaitAgentConnect(lib, client, session, timeout, stopped, pollMillis = 1)

    @Test fun `a child becomes ready before its handshake`() {
        every { session.isAlive() } returns true
        every { lib.MaaAgentClientAlive(client) } returnsMany listOf(0.toByte(), 0.toByte(), 1.toByte())
        every { lib.MaaAgentClientConnect(client) } returns 1.toByte()
        assertEquals(AgentConnectOutcome.CONNECTED, await())
        verify(exactly = 1) { lib.MaaAgentClientConnect(client) }
    }

    @Test fun `an exited child reports diagnostics without waiting thirty seconds`() {
        every { lib.MaaAgentClientAlive(client) } returns 0.toByte()
        every { session.isAlive() } returns false
        assertEquals(AgentConnectOutcome.EXITED_EARLY, await())
        verify(exactly = 1) { session.awaitExitReport() }
        verify(exactly = 0) { lib.MaaAgentClientConnect(any()) }
    }

    @Test fun `a stop before polling prevents the handshake`() {
        assertEquals(AgentConnectOutcome.CANCELLED, await(stopped = { true }))
        verify(exactly = 0) { lib.MaaAgentClientAlive(any()) }
        verify(exactly = 0) { lib.MaaAgentClientConnect(any()) }
    }

    @Test fun `stop while waiting does not wait for the connection deadline`() {
        var checks = 0
        every { lib.MaaAgentClientAlive(client) } returns 0.toByte()
        every { session.isAlive() } returns true
        assertEquals(AgentConnectOutcome.CANCELLED, await(stopped = { ++checks == 3 }))
        verify(exactly = 0) { lib.MaaAgentClientConnect(any()) }
    }

    @Test fun `a live child that never connects times out`() {
        every { lib.MaaAgentClientAlive(client) } returns 0.toByte()
        every { session.isAlive() } returns true
        assertEquals(AgentConnectOutcome.TIMED_OUT, await(timeout = 1))
        verify(exactly = 0) { lib.MaaAgentClientConnect(any()) }
    }

    @Test fun `an unsuccessful handshake is not reported as connected`() {
        every { lib.MaaAgentClientAlive(client) } returns 1.toByte()
        every { lib.MaaAgentClientConnect(client) } returns 0.toByte()
        assertEquals(AgentConnectOutcome.TIMED_OUT, await())
    }
}
