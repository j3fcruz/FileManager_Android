package com.patronhubdevs.filemanager.core.filesystem.fullaccess

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Snapshot of the optional "All files access" capability. */
data class AllFilesState(
    val granted: Boolean = false,
    /** True once the onboarding screen has been displayed; it is never auto-shown again. */
    val promptShown: Boolean = false,
    /** Set when the OS revoked access since the last run; cleared by [AllFilesAccess.consumeRevokedNotice]. */
    val revokedNotice: Boolean = false,
) {
    val showOnboarding: Boolean get() = AllFilesPolicy.shouldShowOnboarding(granted, promptShown)
}

/**
 * Optional full shared-storage access.
 *  - API 30+: `MANAGE_EXTERNAL_STORAGE`, checked with [Environment.isExternalStorageManager] and granted by the
 *    user on a system Settings screen (it cannot be requested with a runtime dialog).
 *  - API 26-29: the equivalent is the legacy READ/WRITE_EXTERNAL_STORAGE runtime permission.
 *
 * The capability is always optional: SAF and MediaStore keep working when it is off, and the app never
 * re-prompts after the user has seen the onboarding screen once.
 */
class AllFilesAccess(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        AllFilesState(granted = queryOs(), promptShown = prefs.getBoolean(K_SHOWN, false)),
    )
    val state: StateFlow<AllFilesState> = _state.asStateFlow()

    /** True when access is granted on a Settings screen (API 30+); false when a runtime dialog is used. */
    val needsSettingsScreen: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    val legacyPermissions: Array<String> =
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    /**
     * Re-reads the OS state (call on every resume: the user may have toggled it in Settings) and persists
     * transitions. Returns what changed so callers can show a one-time notice on revocation.
     */
    fun refresh(): AccessEvent {
        val now = queryOs()
        val wasGranted = prefs.getBoolean(K_GRANTED, false)
        val event = AllFilesPolicy.event(wasGranted, now)
        prefs.edit().putBoolean(K_GRANTED, now).apply()
        _state.value = _state.value.copy(
            granted = now,
            revokedNotice = _state.value.revokedNotice || event == AccessEvent.REVOKED,
        )
        return event
    }

    /** Record that the onboarding was shown so it is never displayed automatically again. */
    fun markPromptShown() {
        prefs.edit().putBoolean(K_SHOWN, true).apply()
        _state.value = _state.value.copy(promptShown = true)
    }

    fun consumeRevokedNotice() {
        _state.value = _state.value.copy(revokedNotice = false)
    }

    /** Intents to try in order; the first one that resolves wins. The last always exists. */
    fun settingsIntents(): List<Intent> {
        val pkg = Uri.parse("package:${context.packageName}")
        val list = ArrayList<Intent>(3)
        if (needsSettingsScreen) {
            list += Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)
            list += Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
        list += appDetailsIntent()
        return list.onEach { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    }

    fun appDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun queryOs(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            legacyPermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        }

    private companion object {
        const val PREFS = "phd_storage_access"
        const val K_GRANTED = "all_files_granted"
        const val K_SHOWN = "onboarding_shown"
    }
}
