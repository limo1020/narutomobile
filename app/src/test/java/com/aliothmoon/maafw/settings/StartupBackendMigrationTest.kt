package com.aliothmoon.maafw.settings

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.aliothmoon.maafw.domain.RemoteBackend
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class StartupBackendMigrationTest {
    private val key = AppSettingsSchema.startupBackend

    @Test fun supportedNewInstallUsesDirectAndListsItFirst() = runTest {
        val migration = StartupBackendMigration(true)
        val result = migration.migrate(emptyPreferences())
        assertEquals("DIRECT", result[key])
        assertFalse(migration.shouldMigrate(result))
        assertEquals(listOf(RemoteBackend.DIRECT, RemoteBackend.SHIZUKU, RemoteBackend.ROOT),
            RemoteBackend.choices(true))
    }

    @Test fun olderAndroidKeepsExternalBackend() = runTest {
        val settings = StartupBackendMigration(false).migrate(emptyPreferences())
        assertEquals("SHIZUKU", settings[key])
        assertEquals(listOf(RemoteBackend.SHIZUKU, RemoteBackend.ROOT), RemoteBackend.choices(false))
    }

    @Test fun implicitlySelectedOldBackendSurvivesUpgrade() = runTest {
        val old = mutablePreferencesOf(AppSettingsSchema.previewFrameRate to "30")
        val result = StartupBackendMigration(true).migrate(old)
        assertEquals("SHIZUKU", result[key])
        assertEquals("30", result[AppSettingsSchema.previewFrameRate])
        assertNull(old[key])
    }

    @Test fun explicitSelectionSurvivesEveryStartup() = runTest {
        val migration = StartupBackendMigration(true)
        for (backend in RemoteBackend.entries) {
            val old = mutablePreferencesOf(key to backend.name)
            assertFalse(migration.shouldMigrate(old))
            assertSame(old, migration.migrate(old))
        }
    }
}
