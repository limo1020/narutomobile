package com.aliothmoon.maafw.settings

import android.os.Build
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import com.aliothmoon.maafw.domain.RemoteBackend

/**
 * A clean install can offer the on-device flow first. Older releases didn't persist their
 * default, but did populate other preferences, so leave their external service usable.
 * Run before migrations that populate defaults on an empty store.
 */
internal class StartupBackendMigration(
    private val directSupported: Boolean = Build.VERSION.SDK_INT >= 31,
) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) =
        currentData[AppSettingsSchema.startupBackend] == null

    override suspend fun migrate(currentData: Preferences): Preferences {
        if (!shouldMigrate(currentData)) return currentData
        val initial = if (directSupported && currentData.asMap().isEmpty()) {
            RemoteBackend.DIRECT
        } else RemoteBackend.SHIZUKU
        return currentData.toMutablePreferences().apply { this[AppSettingsSchema.startupBackend] = initial.name }
    }

    override suspend fun cleanUp() = Unit
}
