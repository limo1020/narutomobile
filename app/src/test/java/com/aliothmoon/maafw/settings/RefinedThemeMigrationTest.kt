package com.aliothmoon.maafw.settings

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.aliothmoon.maafw.theme.ThemeStyle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefinedThemeMigrationTest {
    @Test
    fun freshInstallUsesRefined() = runTest {
        assertEquals(ThemeStyle.REFINED.name, AppSettings().themeStyle)
        assertTrue(RefinedThemeMigration.shouldMigrate(emptyPreferences()))
    }

    @Test
    fun upgradeAppliesSelectedStyleAndPreservesOperationalSettings() = runTest {
        val before = mutablePreferencesOf(
            AppSettingsSchema.themeStyle to "WASHI",
            AppSettingsSchema.previewFrameRate to "30",
            AppSettingsSchema.runMode to "BACKGROUND",
        )
        val after = RefinedThemeMigration.migrate(before)
        assertEquals(ThemeStyle.REFINED.name, after[AppSettingsSchema.themeStyle])
        assertEquals("30", after[AppSettingsSchema.previewFrameRate])
        assertEquals("BACKGROUND", after[AppSettingsSchema.runMode])
        assertFalse(RefinedThemeMigration.shouldMigrate(after))
    }

    @Test
    fun laterThemeSelectionIsKeptOnTheNextLaunch() = runTest {
        val migrated = RefinedThemeMigration.migrate(emptyPreferences()).toMutablePreferences()
        migrated[AppSettingsSchema.themeStyle] = ThemeStyle.DEFAULT.name
        assertFalse(RefinedThemeMigration.shouldMigrate(migrated))
        assertEquals(ThemeStyle.DEFAULT.name, migrated[AppSettingsSchema.themeStyle])
    }
    @Test
    fun explicitAlternativeStyleIsPreserved() = runTest {
        for (style in listOf(ThemeStyle.DEFAULT, ThemeStyle.SEMI_DESIGN, ThemeStyle.REFINED)) {
            val stored = mutablePreferencesOf(AppSettingsSchema.themeStyle to style.name)
            assertFalse(RefinedThemeMigration.shouldMigrate(stored))
            assertEquals(style.name, RefinedThemeMigration.migrate(stored)[AppSettingsSchema.themeStyle])
        }
    }

}
