package com.aliothmoon.maafw.privileged

import com.aliothmoon.maafw.domain.RemoteBackend

data class RemoteAccessState(
    val shizukuAvailable: Boolean = false,
    val shizukuGranted: Boolean = false,
    val rootAvailable: Boolean = false,
    val rootGranted: Boolean = false,
    val configuredBackend: RemoteBackend = RemoteBackend.SHIZUKU,
    val directAvailable: Boolean = false,
    val directGranted: Boolean = false,
) {
    fun isAvailable(backend: RemoteBackend): Boolean {
        return when (backend) {
            RemoteBackend.SHIZUKU -> shizukuAvailable
            RemoteBackend.ROOT -> rootAvailable
            RemoteBackend.DIRECT -> directAvailable
        }
    }

    fun isGranted(backend: RemoteBackend): Boolean {
        return when (backend) {
            RemoteBackend.SHIZUKU -> shizukuGranted
            RemoteBackend.ROOT -> rootGranted
            RemoteBackend.DIRECT -> directGranted
        }
    }
}
