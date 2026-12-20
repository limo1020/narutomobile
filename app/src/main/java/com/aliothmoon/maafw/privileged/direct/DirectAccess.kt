package com.aliothmoon.maafw.privileged.direct

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.domain.RemoteBackend
import com.aliothmoon.maafw.privileged.RemoteAccessCoordinator
import com.aliothmoon.maafw.privileged.RemoteServiceManager
import com.aliothmoon.maafw.privileged.ServiceConnectResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Port metadata is installation-local. A restored preference alone never authorizes a launch. */
internal object DirectAccess {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val record get() = AtomicFile(File(app.noBackupFilesDir, "man-direct.port"))
    private val recordLock = Any()
    private var savedPort: Int? = null
    private val status = MutableStateFlow(DirectStatus())
    val state = status.asStateFlow()
    val supported get() = Build.VERSION.SDK_INT >= 31
    val paired get() = status.value.paired
    val ready get() = paired && status.value.port != null && !status.value.busy

    fun initialize(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        if (!supported) return
        scope.launch {
            val stored = withContext(Dispatchers.IO) {
                synchronized(recordLock) {
                    runCatching { restoredStatus(record.readFully().decodeToString()) }
                        .getOrNull()?.also {
                            savedPort = it.port
                            if (it.paired) DirectRecovery.load(app)
                        }
                }
            }
            if (stored != null && status.value == DirectStatus()) {
                status.value = stored
                RemoteAccessCoordinator.refresh()
            }
        }
    }

    private fun save(port: Int?, legacy: Boolean = false) = synchronized(recordLock) {
        val file = record
        val stream = file.startWrite()
        try {
            stream.write(recordText(port, legacy).toByteArray())
            file.finishWrite(stream)
            savedPort = port
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    fun reportMissingBridge() {
        val current = state.value
        if (selected() && current.paired && !current.busy) {
            status.compareAndSet(current, current.copy(error = R.string.direct_bridge_missing))
        }
    }

    // A manual typo or a transient advertisement must never overwrite the last working port.
    // Called on the connector worker, once the actual service has acknowledged the bridge.
    fun rememberVerifiedPort() {
        synchronized(recordLock) {
            val snapshot = state.value
            val port = snapshot.port ?: return
            if (snapshot.busy || !snapshot.paired || !selected()) return
            if (snapshot.error != null) status.compareAndSet(snapshot, snapshot.copy(error = null))
            if (savedPort != port) runCatching { save(port, snapshot.legacy) }
        }
    }

    fun selected() = RemoteAccessCoordinator.configuredBackend() == RemoteBackend.DIRECT

    // Main-thread gate shared by the dialog and notification. A code is used for one attempt only.
    private var submitting = false
    @Volatile private var lastEndpoint: LocalEndpoint? = null

    fun setup(pairPort: Int?, code: String, connectPort: Int?) {
        scope.launch { submit(pairPort, code, connectPort) }
    }

    fun startByUser(connectPort: Int? = null, onResult: (DirectResult) -> Unit = {}) {
        scope.launch { onResult(submit(null, "", connectPort, userTap = true)) }
    }

    fun configureRecovery(enabled: Boolean) {
        if (submitting || status.value.busy || !selected() || !supported) return
        scope.launch { DirectRecovery.configure(app, enabled) }
    }

    suspend fun submit(
        pairPort: Int?, code: String, connectPort: Int?, userTap: Boolean = false,
        onPaired: () -> Unit = {},
    ): DirectResult = withContext(Dispatchers.Main.immediate) {
        if (Build.VERSION.SDK_INT < 31 || !selected() || submitting || status.value.busy ||
            DirectRecovery.state.value.changing) {
            return@withContext DirectResult.Cancelled
        }
        val pairing = code.isNotEmpty()
        if (!pairing && pairPort == null && connectPort == null && paired &&
            RemoteServiceManager.connectedBackendOrNull() == RemoteBackend.DIRECT
        ) return@withContext DirectResult.Connected
        if ((pairPort != null && (pairPort !in 1024..65535 || pairPort == connectPort)) ||
            (connectPort != null && connectPort !in 1024..65535) ||
            (pairing && !validPairCode(code)) || (!pairing && (!paired || pairPort != null))
        ) return@withContext DirectResult.Cancelled

        var current = status.value.copy(error = null)
        fun finish(outcome: DirectResult): DirectResult {
            status.value = current.copy(error = outcome.error)
            return outcome
        }

        submitting = true
        status.value = current.copy(busy = true)
        var authenticating = pairing
        try {
            val recover = shouldRecover(userTap, DirectRecovery.state.value.enabled, paired,
                pairing || pairPort != null || connectPort != null)
            if (recover) {
                val action = DirectRecovery.prepareUserStart(app)
                com.aliothmoon.maafw.privileged.ServiceBootLogger.event("RECOVERY_START", action.name)
                when (action) {
                    RecoveryAction.PermissionMissing -> return@withContext finish(DirectResult.PermissionMissing)
                    RecoveryAction.NeedWifi -> return@withContext finish(DirectResult.WifiMissing)
                    RecoveryAction.Restricted -> return@withContext finish(DirectResult.Restricted)
                    else -> Unit
                }
                if (!selected()) return@withContext finish(DirectResult.Cancelled)
            }
            if (pairing) {
                val target = pairPort?.let { LocalEndpoint(it) } ?: discoverLocal(app, pairing = true)
                    ?: return@withContext finish(DirectResult.PairPortMissing)
                if (target.port == connectPort) return@withContext finish(DirectResult.PortConflict)
                if (!selected()) return@withContext finish(DirectResult.Cancelled)
                withContext(Dispatchers.IO) {
                    pairHere(deviceAddresses(app, target), target.port, code)
                    save(null)
                }
                authenticating = false
                current = DirectStatus(paired = true)
                status.value = current.copy(busy = true)
                if (!selected()) return@withContext finish(DirectResult.Cancelled)
                onPaired()
            }
            // Starting wireless debugging can rotate its port. Await a local advertisement
            // on that path. Ordinary connections still use the verified endpoint first.
            val target = connectPort?.let { LocalEndpoint(it) }
                ?: savedConnectionEndpoint(pairing || recover, current.port, lastEndpoint)
                ?: discoverLocal(app, pairing = false)
                ?: return@withContext finish(if (recover) DirectResult.RecoveryTimeout else DirectResult.ConnectPortMissing)
            if (!selected()) return@withContext finish(DirectResult.Cancelled)
            lastEndpoint = target
            current = DirectStatus(paired = true, port = target.port, legacy = current.legacy)
            // The service connector needs a ready record before the Binder handshake.
            status.value = current
            RemoteAccessCoordinator.refresh()
            if (!selected()) return@withContext finish(DirectResult.Cancelled)
            val result = RemoteServiceManager.connect()
            current = status.value
            when {
                !selected() -> finish(DirectResult.Cancelled)
                result == ServiceConnectResult.Connected &&
                    RemoteServiceManager.connectedBackendOrNull() == RemoteBackend.DIRECT -> finish(DirectResult.Connected)
                result is ServiceConnectResult.Failed &&
                    (result.error is DirectBridgeUnavailable || result.error.cause is DirectBridgeUnavailable) ->
                    finish(DirectResult.BridgeMissing)
                else -> finish(DirectResult.ConnectionFailed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: LinkageError) {
            finish(DirectResult.Unsupported)
        } catch (_: EndpointUnavailable) {
            finish(if (authenticating) DirectResult.PairClosed else DirectResult.ConnectionFailed)
        } catch (_: Exception) {
            finish(if (authenticating) DirectResult.PairFailed else DirectResult.ConnectionFailed)
        } finally {
            submitting = false
            if (status.value.busy) status.value = current
            RemoteAccessCoordinator.refresh()
        }
    }

    fun disconnect() {
        if (!status.value.busy && !submitting && !DirectRecovery.state.value.changing && selected())
            RemoteServiceManager.unbind()
    }

    fun forget() {
        if (status.value.busy || submitting || DirectRecovery.state.value.changing || !selected()) return
        lastEndpoint = null
        val previous = status.value
        val session = RemoteServiceManager.serviceOrNull()?.takeIf {
            RemoteServiceManager.connectedBackendOrNull() == RemoteBackend.DIRECT
        }
        status.value = DirectStatus(busy = true)
        RemoteAccessCoordinator.refresh()
        scope.launch {
            status.value = withContext(Dispatchers.IO) {
                runCatching {
                    LocalIdentity.forget()
                    synchronized(recordLock) {
                        record.delete()
                        savedPort = null
                    }
                    DirectRecovery.clearOnForget(app, session)
                    DirectStatus()
                }.getOrElse { previous.copy(error = R.string.direct_forget_failed) }
            }
            if (RemoteServiceManager.connectedBackendOrNull() == RemoteBackend.DIRECT) RemoteServiceManager.unbind()
            RemoteAccessCoordinator.refresh()
        }
    }

    fun acceptsLaunch(command: String): Boolean {
        if (!selected() || !ready) return false
        val path = app.applicationInfo.nativeLibraryDir + "/liblauncher.so"
        return command.startsWith("'$path' --apk=") &&
            listOf("direct_service", "direct_logcat").any { " --process-name='" + app.packageName + ":" + it + "'" in command }
    }

    fun resolveConnection() = checkNotNull(state.value.port)

    fun addressesFor(port: Int) =
        deviceAddresses(app, lastEndpoint?.takeIf { it.port == port } ?: LocalEndpoint(port))

    // Only retry a refused TCP connection, never a rejected pairing or a submitted launch.
    fun refreshedPort(previous: Int): Int? {
        if (!ready || !selected()) return null
        // Spawn runs synchronously on the connector's worker thread.
        val endpoint = runBlocking { discoverLocal(app, pairing = false) } ?: return null
        val port = endpoint.port.takeUnless { it == previous } ?: return null
        val old = state.value
        if (old.port != previous || old.busy || !selected()) return null
        if (!status.compareAndSet(old, old.copy(port = port))) return null
        lastEndpoint = endpoint
        return port
    }
}

internal fun savedConnectionEndpoint(pairing: Boolean, port: Int?, previous: LocalEndpoint?): LocalEndpoint? {
    if (pairing || port == null) return null
    return previous?.takeIf { it.port == port } ?: LocalEndpoint(port)
}

internal data class DirectStatus(
    val paired: Boolean = false,
    val port: Int? = null,
    val busy: Boolean = false,
    val error: Int? = null,
    val legacy: Boolean = false,
)

// A cancelled attempt with a new key must not displace an already paired key.
internal fun restoredStatus(text: String): DirectStatus {
    val value = text.removePrefix("v2:")
    val port = localPort(value)
    if (value != "paired" && port == null) return DirectStatus()
    return DirectStatus(paired = true, port = port, legacy = value == text)
}

internal fun recordText(port: Int?, legacy: Boolean) =
    (if (legacy) "" else "v2:") + (port?.toString() ?: "paired")

internal enum class DirectResult(val error: Int? = null) {
    Connected,
    Cancelled,
    PairPortMissing(R.string.direct_pair_port_missing),
    PairClosed(R.string.direct_pair_closed),
    PortConflict(R.string.direct_invalid),
    PairFailed(R.string.direct_pair_failed),
    ConnectPortMissing(R.string.direct_need_port),
    PermissionMissing(R.string.recovery_missing),
    WifiMissing(R.string.recovery_need_wifi),
    Restricted(R.string.recovery_restricted),
    RecoveryTimeout(R.string.recovery_timeout),
    ConnectionFailed(R.string.direct_connect_failed),
    BridgeMissing(R.string.direct_bridge_missing),
    Unsupported(R.string.direct_unsupported),
}
