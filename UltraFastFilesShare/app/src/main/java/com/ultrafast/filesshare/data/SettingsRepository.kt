package com.ultrafast.filesshare.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class ThemeMode { SYSTEM, DARK, LIGHT }

data class AppSettings(
    val deviceName: String,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notificationsEnabled: Boolean = true,
    /** Off by default. When on, incoming connections are accepted without the digit check — see warning in Settings. */
    val autoAcceptConnections: Boolean = false,
    /** SAF tree Uri of a user-chosen destination folder, or null for Downloads/UltraFastFilesShare. */
    val destinationTreeUri: String? = null
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "uffs_settings")

/** Persists user settings (device name, theme, folder) in Preferences DataStore. */
class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore

    val settings: Flow<AppSettings> = dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            AppSettings(
                deviceName = prefs[KEY_DEVICE_NAME]?.takeIf { it.isNotBlank() } ?: defaultDeviceName(),
                themeMode = runCatching { ThemeMode.valueOf(prefs[KEY_THEME].orEmpty()) }
                    .getOrDefault(ThemeMode.SYSTEM),
                notificationsEnabled = prefs[KEY_NOTIFICATIONS] ?: true,
                autoAcceptConnections = prefs[KEY_AUTO_ACCEPT] ?: false,
                destinationTreeUri = prefs[KEY_DESTINATION_TREE]?.takeIf { it.isNotBlank() }
            )
        }

    suspend fun setDeviceName(name: String) {
        val clean = name.trim().take(48).ifBlank { defaultDeviceName() }
        dataStore.edit { it[KEY_DEVICE_NAME] = clean }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME] = mode.name }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFICATIONS] = enabled }
    }

    suspend fun setAutoAcceptConnections(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_ACCEPT] = enabled }
    }

    suspend fun setDestinationTreeUri(uriString: String?) {
        dataStore.edit { prefs ->
            if (uriString.isNullOrBlank()) prefs.remove(KEY_DESTINATION_TREE)
            else prefs[KEY_DESTINATION_TREE] = uriString
        }
    }

    fun defaultDeviceName(): String {
        val model = Build.MODEL?.trim()
        return if (model.isNullOrBlank()) "My Phone" else model
    }

    private companion object {
        val KEY_DEVICE_NAME = stringPreferencesKey("device_name")
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val KEY_AUTO_ACCEPT = booleanPreferencesKey("auto_accept_connections")
        val KEY_DESTINATION_TREE = stringPreferencesKey("destination_tree_uri")
    }
}
