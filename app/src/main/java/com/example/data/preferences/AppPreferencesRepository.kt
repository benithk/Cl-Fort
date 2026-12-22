package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cleFortDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clefort_preferences"
)

data class AppPreferences(
    val darkTheme: Boolean = true,
    val clipboardClearSeconds: Int = 30,
    val autoLockMinutes: Int = 5,
    val screenshotProtection: Boolean = false,
)

class AppPreferencesRepository(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val CLIPBOARD_CLEAR_SECONDS = intPreferencesKey("clipboard_clear_seconds")
        val AUTO_LOCK_MINUTES = intPreferencesKey("auto_lock_minutes")
        val SCREENSHOT_PROTECTION = booleanPreferencesKey("screenshot_protection")
    }

    val preferences: Flow<AppPreferences> = context.applicationContext.cleFortDataStore.data.map { prefs ->
        AppPreferences(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            clipboardClearSeconds = prefs[Keys.CLIPBOARD_CLEAR_SECONDS] ?: 30,
            autoLockMinutes = prefs[Keys.AUTO_LOCK_MINUTES] ?: 5,
            screenshotProtection = prefs[Keys.SCREENSHOT_PROTECTION] ?: false,
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.applicationContext.cleFortDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setClipboardClearSeconds(seconds: Int) {
        context.applicationContext.cleFortDataStore.edit { it[Keys.CLIPBOARD_CLEAR_SECONDS] = seconds }
    }

    suspend fun setAutoLockMinutes(minutes: Int) {
        context.applicationContext.cleFortDataStore.edit { it[Keys.AUTO_LOCK_MINUTES] = minutes }
    }

    suspend fun setScreenshotProtection(enabled: Boolean) {
        context.applicationContext.cleFortDataStore.edit { it[Keys.SCREENSHOT_PROTECTION] = enabled }
    }
}
