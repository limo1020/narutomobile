package com.aliothmoon.maafw.privileged.direct

import com.aliothmoon.maafw.domain.RemoteBackend
import com.aliothmoon.maafw.privileged.RemoteAccessState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class DirectTest {
    @Test fun reconnectReusesOnlyTheMatchingLocalEndpoint() {
        val previous = LocalEndpoint(35400)
        assertSame(previous, savedConnectionEndpoint(false, 35400, previous))
        assertEquals(39001, savedConnectionEndpoint(false, 39001, previous)?.port)
        assertNull(savedConnectionEndpoint(true, 35400, previous))
        assertNull(savedConnectionEndpoint(false, null, previous))
    }

    @Test fun acceptsOnlyLocalPortNumbers() {
        for (value in listOf("", "0", "22", "1023", "65536", "-5555", "10.0.0.1:5555", "5555\n", "+5555", "5999;")) {
            assertNull(localPort(value))
        }
        assertEquals(1024, localPort("1024"))
        assertEquals(65535, localPort("65535"))
    }

    @Test fun sixDigitsPreserveLeadingZeroes() {
        assertTrue(validPairCode("001234"))
        listOf("12345", "1234567", "１２３４５６", "abcd12", " 12345").forEach { assertFalse(validPairCode(it)) }
    }

    @Test fun backendAccessNeverFallsBackToAnotherMethod() {
        val old = RemoteAccessState(rootGranted = true, shizukuGranted = true)
        assertFalse(old.isGranted(RemoteBackend.DIRECT))
        val direct = RemoteAccessState(directAvailable = true, directGranted = true)
        assertTrue(direct.isGranted(RemoteBackend.DIRECT))
        assertFalse(direct.isGranted(RemoteBackend.SHIZUKU))
        assertFalse(direct.isGranted(RemoteBackend.ROOT))
    }

    @Test fun publicIdentityUsesAdbWireFormat() {
        val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public as RSAPublicKey
        val info = encodeIdentity(key)
        assertEquals(8192, info.size)
        assertEquals(0, info.first().toInt())
        val data = info.decodeToString(1).substringBefore('\u0000')
        assertTrue(data.endsWith(" MAN@localhost"))
        val blob = Base64.getDecoder().decode(data.substringBefore(' '))
        val bytes = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(524, blob.size)
        assertEquals(64, bytes.int)
        assertEquals(65537, bytes.getInt(520))
        assertEquals(key.modulus, java.math.BigInteger(1, blob.copyOfRange(8, 264).reversedArray()))
    }

    private fun exchange(version: Int, kind: Int, length: Int): PairExchange {
        val raw = ByteArrayOutputStream()
        DataOutputStream(raw).use {
            it.writeByte(version)
            it.writeByte(kind)
            it.writeInt(length)
            it.write(ByteArray(32) { 42 })
        }
        return PairExchange(DataInputStream(raw.toByteArray().inputStream()), DataOutputStream(ByteArrayOutputStream()))
    }

    @Test fun rejectsMalformedPairingResponsesBeforeAllocating() {
        for (frame in listOf(exchange(2,0,32), exchange(1,1,32), exchange(1,0,Int.MAX_VALUE), exchange(1,0,-1))) {
            assertThrows(IllegalStateException::class.java) { frame.exchange(0, ByteArray(32)) }
        }
        assertArrayEquals(ByteArray(32) { 42 }, exchange(1,0,32).exchange(0, ByteArray(32)))
    }

    @Test fun transportRejectsTruncationOversizeAndBadChecksum() {
        val raw = ByteArrayOutputStream()
        LocalFrames(DataInputStream(ByteArrayInputStream(byteArrayOf())), raw).send(1234, 1, 2, "hello")
        fun decode(bytes: ByteArray) = LocalFrames(DataInputStream(bytes.inputStream()), raw).receive()
        assertEquals(LocalFrames.Frame(1234,1,2), decode(raw.toByteArray()))
        assertThrows(java.io.EOFException::class.java) { decode(raw.toByteArray().copyOf(20)) }
        for (pos in listOf(0,15,20,24)) {
            val bytes = raw.toByteArray()
            bytes[pos] = 127
            assertThrows(IllegalStateException::class.java) { decode(bytes) }
        }
    }
}
