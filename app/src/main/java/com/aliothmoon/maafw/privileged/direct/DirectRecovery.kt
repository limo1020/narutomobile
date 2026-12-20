package com.aliothmoon.maafw.privileged.direct

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.UserManager
import android.provider.Settings
import android.util.AtomicFile
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.RemoteService
import com.aliothmoon.maafw.domain.RemoteBackend
import com.aliothmoon.maafw.privileged.RemoteServiceManager
import com.aliothmoon.maafw.privileged.ServiceBootLogger
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** A consent record is local to this installation. System permission alone is never consent. */
internal data class RecoveryStatus(
    val enabled: Boolean = false,
    val changing: Boolean = false,
    val notice: Int? = null,
    val unusedPermission: Boolean = false,
)

internal fun restoredRecovery(consented: Boolean, permitted: Boolean) = when {
    consented && permitted -> RecoveryStatus(enabled = true)
    consented -> RecoveryStatus(notice = R.string.recovery_missing)
    permitted -> RecoveryStatus(unusedPermission = true, notice = R.string.recovery_local_only)
    else -> RecoveryStatus()
}

internal enum class RecoveryAction { Normal, OpenWireless, PermissionMissing, Restricted, NeedWifi }

internal fun shouldRecover(userTap: Boolean, consent: Boolean, paired: Boolean, connectingManually: Boolean) =
    userTap && consent && paired && !connectingManually

internal fun recoveryAction(
    permitted: Boolean, restricted: Boolean, onWifi: Boolean,
): RecoveryAction = when {
    !permitted -> RecoveryAction.PermissionMissing
    restricted -> RecoveryAction.Restricted
    !onWifi -> RecoveryAction.NeedWifi
    else -> RecoveryAction.OpenWireless
}

internal object DirectRecovery {
    private val status = MutableStateFlow(RecoveryStatus())
    val state = status.asStateFlow()
    private const val MANAGED = "v1:managed"
    private const val EXISTING = "v1:existing"
    private fun marker(app: Context) = AtomicFile(File(app.noBackupFilesDir, "man-direct.recovery"))
    private fun read(app: Context) =
        runCatching { marker(app).readFully().decodeToString() }.getOrNull()

    private fun permitted(app: Context) =
        app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun restricted(app: Context) = runCatching {
        app.getSystemService(UserManager::class.java)?.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES) != false ||
            app.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false
    }.getOrDefault(true)

    @Suppress("DEPRECATION")
    private fun hasWifi(app: Context): Boolean = runCatching {
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return false
        manager.allNetworks.any {
            manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }.getOrDefault(false)

    // Called on the existing I/O worker before the saved pairing becomes visible.
    fun load(app: Context) {
        status.value = restoredRecovery(read(app) in listOf(MANAGED, EXISTING), permitted(app))
    }

    private fun liveService(): RemoteService? =
        if (RemoteServiceManager.connectedBackendOrNull() == RemoteBackend.DIRECT)
            RemoteServiceManager.serviceOrNull() else null

    // Only reached from the confirmation button in the secure pairing dialog.
    suspend fun configure(app: Context, enable: Boolean) {
        val prior = state.value
        if (prior.changing || !DirectAccess.selected() || (enable && !DirectAccess.paired)) return
        val service = liveService()
        if (enable && service == null) return
        status.value = prior.copy(changing = true, notice = null)
        try {
            status.value = withContext(Dispatchers.IO) {
                if (enable) enableForInstall(app, checkNotNull(service))
                else clear(app, service, removeUnused = prior.unusedPermission)
            }
            ServiceBootLogger.event("RECOVERY_PREFERENCE", "enabled=${state.value.enabled}")
        } finally {
            if (state.value.changing) status.value = prior.copy(notice = R.string.recovery_failed)
        }
    }

    private fun enableForInstall(app: Context, service: RemoteService): RecoveryStatus {
        if (restricted(app)) return RecoveryStatus(notice = R.string.recovery_restricted)
        val existing = permitted(app)
        val owned = !existing || read(app) == MANAGED
        if (!existing) {
            if (!DirectAccess.selected() || !DirectAccess.paired || liveService() !== service)
                return RecoveryStatus(notice = R.string.recovery_failed)
            runCatching { service.setDirectRecoveryPermission(true) }
            if (!permitted(app)) return RecoveryStatus(notice = R.string.recovery_failed)
        }
        val file = marker(app)
        return try {
            check(DirectAccess.selected() && DirectAccess.paired)
            val stream = file.startWrite()
            try {
                stream.write((if (owned) MANAGED else EXISTING).toByteArray())
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
            RecoveryStatus(enabled = true)
        } catch (_: Exception) {
            if (!existing) runCatching { service.setDirectRecoveryPermission(false) }
            RecoveryStatus(notice = R.string.recovery_failed)
        }
    }

    // Forget the user's choice first. A system revocation may stop our application process.
    private fun clear(app: Context, service: RemoteService?, removeUnused: Boolean = false): RecoveryStatus {
        val owned = read(app) == MANAGED
        marker(app).delete()
        if (read(app) != null) return RecoveryStatus(enabled = true, notice = R.string.recovery_off_failed)
        if ((owned || removeUnused) && permitted(app)) {
            runCatching { service?.setDirectRecoveryPermission(false) }
        }
        return restoredRecovery(consented = false, permitted = permitted(app))
    }

    fun clearOnForget(app: Context, service: RemoteService?) {
        status.value = clear(app, service)
    }

    /** No boot, lifecycle, scheduler or notification callback calls this method. */
    suspend fun prepareUserStart(app: Context): RecoveryAction = withContext(Dispatchers.IO) {
        val saved = read(app)
        if (!state.value.enabled || (saved != MANAGED && saved != EXISTING)) return@withContext RecoveryAction.Normal
        val action = recoveryAction(
            permitted = permitted(app), restricted = restricted(app), onWifi = hasWifi(app),
        )
        if (action == RecoveryAction.PermissionMissing) {
            status.value = RecoveryStatus(notice = R.string.recovery_missing)
        }
        if (action != RecoveryAction.OpenWireless) return@withContext action
        if (liveService() != null || !DirectAccess.selected() || !DirectAccess.paired) {
            return@withContext RecoveryAction.Normal
        }
        val allowed = runCatching {
            Settings.Global.putInt(app.contentResolver, "adb_wifi_enabled", 1)
        }.getOrDefault(false)
        if (allowed) action else RecoveryAction.Restricted
    }
}
