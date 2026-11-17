package com.patronhubdevs.filemanager.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "phd_settings")

data class AppSettings(
    val themeMode: String = "SYSTEM",       // SYSTEM | LIGHT | DARK
    val dynamicColor: Boolean = false,    // brand blue by default; dynamic color is opt-in
    val showHidden: Boolean = false,
    val gridLayout: Boolean = false,
    val sortField: String = "NAME",
    val sortDescending: Boolean = false,
    val appLockEnabled: Boolean = false,    // biometric/PIN gate
    val biometricEnabled: Boolean = false,
    val autoLockSeconds: Long = 30,
    val confirmDelete: Boolean = true,
)

/** Non-secret preferences. Secrets (PIN record, passwords) never go through here. */
class SettingsRepository(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic")
        val hidden = booleanPreferencesKey("hidden")
        val grid = booleanPreferencesKey("grid")
        val sortField = stringPreferencesKey("sort_field")
        val sortDesc = booleanPreferencesKey("sort_desc")
        val lock = booleanPreferencesKey("lock")
        val bio = booleanPreferencesKey("bio")
        val autoLock = longPreferencesKey("auto_lock")
        val confirmDelete = booleanPreferencesKey("confirm_delete")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = p[K.theme] ?: "SYSTEM",
            dynamicColor = p[K.dynamic] ?: false,
            showHidden = p[K.hidden] ?: false,
            gridLayout = p[K.grid] ?: false,
            sortField = p[K.sortField] ?: "NAME",
            sortDescending = p[K.sortDesc] ?: false,
            appLockEnabled = p[K.lock] ?: false,
            biometricEnabled = p[K.bio] ?: false,
            autoLockSeconds = p[K.autoLock] ?: 30,
            confirmDelete = p[K.confirmDelete] ?: true,
        )
    }

    suspend fun update(block: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val n = block(
                AppSettings(
                    p[K.theme] ?: "SYSTEM", p[K.dynamic] ?: true, p[K.hidden] ?: false, p[K.grid] ?: false,
                    p[K.sortField] ?: "NAME", p[K.sortDesc] ?: false, p[K.lock] ?: false, p[K.bio] ?: false,
                    p[K.autoLock] ?: 30, p[K.confirmDelete] ?: true,
                ),
            )
            p[K.theme] = n.themeMode; p[K.dynamic] = n.dynamicColor; p[K.hidden] = n.showHidden
            p[K.grid] = n.gridLayout; p[K.sortField] = n.sortField; p[K.sortDesc] = n.sortDescending
            p[K.lock] = n.appLockEnabled; p[K.bio] = n.biometricEnabled
            p[K.autoLock] = n.autoLockSeconds; p[K.confirmDelete] = n.confirmDelete
        }
    }
}

/**
 * Process-wide lock state. Starts LOCKED when the app lock is enabled; relocks after the app has
 * been in the background longer than the configured timeout.
 */
class AppLockState(private val clock: () -> Long = System::currentTimeMillis) {
    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()
    private var backgroundedAt: Long = 0

    fun unlock() { _locked.value = false }
    fun lock() { _locked.value = true }

    fun onBackgrounded() { backgroundedAt = clock() }

    fun onForegrounded(lockEnabled: Boolean, timeoutSeconds: Long) {
        if (!lockEnabled) { _locked.value = false; return }
        if (backgroundedAt != 0L && clock() - backgroundedAt >= timeoutSeconds * 1000) _locked.value = true
    }
}
