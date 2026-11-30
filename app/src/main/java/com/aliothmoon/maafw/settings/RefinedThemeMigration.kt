package com.aliothmoon.maafw.settings

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import com.aliothmoon.maafw.theme.ThemeStyle

/** 替换已停用的和纸主题；明确选择其他风格的用户不受影响。 */
internal object RefinedThemeMigration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        val stored = currentData[AppSettingsSchema.themeStyle]
        return stored == null || stored == "WASHI"
    }

    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.toMutablePreferences().apply {
            if (this[AppSettingsSchema.themeStyle] == null || this[AppSettingsSchema.themeStyle] == "WASHI") {
                this[AppSettingsSchema.themeStyle] = ThemeStyle.REFINED.name
            }
        }.toPreferences()

    override suspend fun cleanUp() = Unit
}
