package com.aliothmoon.maafw.privileged.direct

import android.os.IBinder
import com.aliothmoon.maafw.RemoteService
import com.aliothmoon.maafw.domain.RemoteBackend
import com.aliothmoon.maafw.privileged.ProcessServiceConnectorBackend
import com.aliothmoon.maafw.privileged.ProcessSpawner
import com.aliothmoon.maafw.privileged.SpawnHandle
import com.aliothmoon.maafw.remote.RemoteServiceImpl
import java.io.DataInputStream
import java.io.OutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object DirectConnector : ProcessServiceConnectorBackend(DirectLauncher) {
    override val backend = RemoteBackend.DIRECT
    override val eventPrefix = "LOCAL"
    override val processNameSuffix = "direct_service"
    override val serviceClass = RemoteServiceImpl::class.java
    override val logFileName = "direct_launch_debug.log"
    override val worstCaseConnectMs get() = super.worstCaseConnectMs + 18_000L

    override suspend fun prepareConnection(app: android.content.Context, token: String) =
        DirectSessionClient.prepare(app, token)

    override fun connectionVerified(token: String, binder: IBinder) = DirectSessionClient.connected(token, binder)
    override fun releaseConnection(token: String) = DirectSessionClient.release(token)

    override fun verifyService(binder: IBinder) {
        // A translated UI process can run even when the system process cannot load libbridge.
        val report = RemoteService.Stub.asInterface(binder).version()
        if (!directBridgeReady(report)) {
            DirectAccess.reportMissingBridge()
            throw DirectBridgeUnavailable()
        }
        DirectAccess.rememberVerifiedPort()
    }
}

internal class DirectBridgeUnavailable : IllegalStateException("Local native bridge unavailable")
internal fun directBridgeReady(report: String?) =
    report?.substringBefore(' ') == "bridge=LibBridge" && report.substringAfter(" uid=", "").substringBefore(' ') == "2000"

private const val VERSION = 0x01000000
private const val MAX_DATA = 4096
private const val CNXN = 0x4e584e43
private const val STLS = 0x534c5453
private const val OPEN = 0x4e45504f
private const val OKAY = 0x59414b4f
private const val WRTE = 0x45545257
private const val CLSE = 0x45534c43

// Minimal framed transport, based on the public ADB protocol (Shizuku 13.6.0).
internal class LocalFrames(private val input: DataInputStream, private val output: OutputStream) {
    constructor(socket: Socket) : this(DataInputStream(socket.getInputStream()), socket.getOutputStream())
    data class Frame(val type: Int, val remote: Int, val local: Int)
    private fun sum(bytes: ByteArray) = bytes.sumOf { it.toInt() and 255 }

    fun send(type: Int, local: Int, remote: Int, text: String? = null) {
        val payload = if (text == null) byteArrayOf() else (text + '\u0000').toByteArray()
        require(payload.size <= MAX_DATA)
        val message = ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(type).putInt(local).putInt(remote).putInt(payload.size)
            .putInt(sum(payload)).putInt(type.inv()).put(payload)
        output.write(message.array())
        output.flush()
    }

    fun receive(): Frame {
        val header = ByteBuffer.wrap(ByteArray(24).also(input::readFully)).order(ByteOrder.LITTLE_ENDIAN)
        val frame = Frame(header.int, header.int, header.int)
        val length = header.int
        val checksum = header.int
        check(header.int == frame.type.inv() && length in 0..MAX_DATA)
        val payload = ByteArray(length).also(input::readFully)
        check(checksum == 0 || sum(payload) == checksum)
        return frame
    }
}

// Private to the app. Only the two built-in service connectors can supply their launch spec.
// No user command, host, plaintext ADB fallback, network listener or persistent shell.
internal object DirectLauncher : ProcessSpawner {
    override fun wrapCommand(launcherPath: String, invocation: String) =
        "$invocation </dev/null >/dev/null 2>&1 &"

    override fun spawn(command: String): SpawnHandle? {
        check(DirectAccess.acceptsLaunch(command))
        val port = DirectAccess.resolveConnection()
        try {
            return launchAt(port, command)
        } catch (_: EndpointUnavailable) {
            val changed = DirectAccess.refreshedPort(port)
            if (changed != null) return launchAt(changed, command)
            throw IllegalStateException("Local wireless debugging unavailable")
        }
    }

    private fun launchAt(port: Int, command: String): SpawnHandle? {
        try {
            val identity = LocalIdentity.load(create = false, legacy = DirectAccess.state.value.legacy)
            localConnection(DirectAccess.addressesFor(port), port) { socket ->
                val initial = LocalFrames(socket)
                initial.send(CNXN, VERSION, MAX_DATA, "host::features=shell_v2")
                check(initial.receive().type == STLS)
                initial.send(STLS, VERSION, 0)
                identity.secure(socket).use { tls ->
                    val wire = LocalFrames(tls)
                    check(wire.receive().type == CNXN)
                    check(DirectAccess.acceptsLaunch(command))
                    wire.send(OPEN, 1, 0, "shell,v2,raw:$command")
                    val ack = wire.receive()
                    check(ack.type == OKAY && ack.local == 1 && ack.remote != 0)
                    // The existing Binder handshake, not the shell exit status, confirms readiness.
                    for (i in 0..16) {
                        val event = wire.receive()
                        check(event.local == 1 && event.remote == ack.remote)
                        if (event.type == CLSE) return null
                        check(event.type == WRTE)
                        wire.send(OKAY, 1, ack.remote)
                    }
                    error("Unexpected launcher output")
                }
            }
        } catch (e: EndpointUnavailable) {
            throw e
        } catch (_: Exception) {
            throw IllegalStateException("Local wireless debugging connection failed")
        }
    }

    // A late Binder after cancellation is rejected by the existing one-use bootstrap registry.
    override fun killResidual(processName: String) = Unit
}
