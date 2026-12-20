package com.aliothmoon.maafw.privileged.direct

import android.net.ssl.SSLSockets
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket

internal fun localPort(text: String): Int? = text.takeIf {
    it.length in 4..5 && it.all { c -> c in '0'..'9' }
}?.toIntOrNull()?.takeIf { it in 1024..65535 }

internal fun validPairCode(text: String) = text.length == 6 && text.all { it in '0'..'9' }

// Try only verified local addresses, and only before any TLS or ADB exchange has begun.
internal class EndpointUnavailable : java.io.IOException()

internal inline fun <T> localConnection(addresses: List<InetAddress>, port: Int, block: (Socket) -> T): T {
    require(port in 1024..65535)
    for (address in addresses) {
        if (!address.isOnDevice()) continue
        Socket(Proxy.NO_PROXY).use { socket ->
            socket.tcpNoDelay = true
            socket.soTimeout = 6000
            try {
                socket.connect(InetSocketAddress(address, port), 1500)
            } catch (_: java.io.IOException) {
                return@use
            }
            require(socket.isLocalPeer())
            return block(socket)
        }
    }
    throw EndpointUnavailable()
}

internal fun Socket.isLocalPeer() = inetAddress.isOnDevice() &&
    (inetAddress.isLoopbackAddress || inetAddress == localAddress)

@Keep
internal class PairExchange(private val input: DataInputStream, private val output: DataOutputStream) {
    external fun pair(password: ByteArray, info: ByteArray): Boolean

    // ADB pairing v1 uses a big-endian length. Check it before allocating.
    fun exchange(kind: Int, data: ByteArray): ByteArray {
        val length = when (kind) { 0 -> 32; 1 -> 8208; else -> error("Invalid pairing stage") }
        require(data.size == length)
        output.apply {
            writeByte(1)
            writeByte(kind)
            writeInt(length)
            write(data)
            flush()
        }
        check(input.readUnsignedByte() == 1 && input.readUnsignedByte() == kind && input.readInt() == length)
        return ByteArray(length).also(input::readFully)
    }
}

@RequiresApi(31)
internal fun pairHere(addresses: List<InetAddress>, port: Int, code: String) {
    require(validPairCode(code))
    System.loadLibrary("man_pair")
    val identity = LocalIdentity.load(create = true)
    localConnection(addresses, port) { socket ->
        identity.secure(socket).use { tls ->
            val binding = checkNotNull(SSLSockets.exportKeyingMaterial(tls, "adb-label\u0000", null, 64))
            val password = code.toByteArray() + binding
            try {
                val session = PairExchange(DataInputStream(tls.inputStream), DataOutputStream(tls.outputStream))
                check(session.pair(password, identity.publicInfo))
            } finally {
                password.fill(0)
                binding.fill(0)
            }
        }
    }
}
