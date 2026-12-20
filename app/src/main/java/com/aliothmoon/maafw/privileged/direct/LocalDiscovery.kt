package com.aliothmoon.maafw.privileged.direct

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

internal fun InetAddress.isOnDevice(): Boolean {
    if (isAnyLocalAddress || isMulticastAddress) return false
    return isLoopbackAddress || runCatching { NetworkInterface.getByInetAddress(this) != null }.getOrDefault(false)
}

// Do not retain IPs on disk. The OS can reassign the same address after switching networks.
internal data class LocalEndpoint(val port: Int, val address: InetAddress? = null) {
    init { require(port in 1024..65535) }
}

private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

/** Only for ROMs which bind wireless debugging to the handset's Wi-Fi address. */
internal fun deviceAddresses(context: Context, endpoint: LocalEndpoint): List<InetAddress> {
    val candidates = linkedSetOf<InetAddress>()
    endpoint.address?.let { candidates.add(it) }
    candidates.add(loopback)
    runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching
        val network = manager.activeNetwork ?: return@runCatching
        if (manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
            manager.getLinkProperties(network)?.linkAddresses?.map { it.address }
                ?.firstOrNull { it is Inet4Address }?.let { candidates.add(it) }
        }
    }
    return candidates.filter { it.isOnDevice() }
}

@Suppress("DEPRECATION")
private fun NsdServiceInfo.onDeviceEndpoint(): LocalEndpoint? {
    if (port !in 1024..65535) return null
    val candidates = if (Build.VERSION.SDK_INT >= 34) hostAddresses else listOfNotNull(host)
    val selected = candidates.sortedBy { if (it is Inet4Address) 0 else 1 }.firstOrNull { it.isOnDevice() }
    return selected?.let { LocalEndpoint(port, it) }
}

/** Look up one of Android's two DNS-SD records. Most importantly, never connect to a peer phone.
 * Legacy Android can resolve only one advertisement at a time. Serialize and release on every exit.
 */
@Suppress("DEPRECATION")
internal suspend fun discoverLocal(context: Context, pairing: Boolean): LocalEndpoint? =
    withContext(Dispatchers.IO) {
        val manager = context.getSystemService(NsdManager::class.java) ?: return@withContext null
        val type = if (pairing) "_adb-tls-pairing._tcp" else "_adb-tls-connect._tcp"
        val closed = AtomicBoolean()
        val started = AtomicBoolean()
        val stopped = AtomicBoolean()
        lateinit var listener: NsdManager.DiscoveryListener
        fun close() {
            closed.set(true)
            if (started.get() && stopped.compareAndSet(false, true)) {
                runCatching { manager.stopServiceDiscovery(listener) }
            }
        }

        try {
            withTimeoutOrNull(4500L) {
                suspendCancellableCoroutine { continuation ->
                    val pending = ArrayDeque<NsdServiceInfo>()
                    var resolving = false
                    // These callbacks run on the NSD event thread, not the activity.
                    fun resolveNext() {
                        if (closed.get() || resolving || pending.isEmpty()) return
                        val entry = pending.removeFirst()
                        resolving = true
                        val resolver = object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                resolving = false
                                resolveNext()
                            }
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                resolving = false
                                if (closed.get()) return
                                val result = info.onDeviceEndpoint()
                                if (result == null) {
                                    resolveNext()
                                } else if (closed.compareAndSet(false, true)) {
                                    continuation.resume(result)
                                }
                            }
                        }
                        runCatching { manager.resolveService(entry, resolver) }.onFailure {
                            resolving = false
                            resolveNext()
                        }
                    }
                    listener = object : NsdManager.DiscoveryListener {
                        override fun onDiscoveryStarted(serviceType: String) {
                            started.set(true)
                            if (closed.get()) close()
                        }
                        override fun onServiceFound(info: NsdServiceInfo) {
                            if (closed.get() || pending.size >= 24) return
                            pending.add(info)
                            resolveNext()
                        }
                        override fun onServiceLost(info: NsdServiceInfo) {
                            pending.removeAll { it.serviceName == info.serviceName }
                        }
                        override fun onDiscoveryStopped(serviceType: String) = Unit
                        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                            if (closed.compareAndSet(false, true)) continuation.resume(null)
                        }
                        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    }
                    continuation.invokeOnCancellation { close() }
                    runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure {
                        if (closed.compareAndSet(false, true)) continuation.resume(null)
                    }
                }
            }
        } finally {
            close()
        }
    }
