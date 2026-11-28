package com.patronhubdevs.filemanager.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.security.AppLockState
import com.patronhubdevs.filemanager.core.security.AppSettings
import com.patronhubdevs.filemanager.core.security.PinCheck
import com.patronhubdevs.filemanager.core.security.PinManager
import com.patronhubdevs.filemanager.core.security.RecoveryCodeManager
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val pinSet: Boolean = false,
    val message: String? = null,
    /** Unused backup codes left (0 = none created). */
    val backupCodesLeft: Int = 0,
    /** Freshly generated codes, shown exactly once; null when no dialog is pending. */
    val newBackupCodes: List<String>? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val pin: PinManager,
    private val lock: AppLockState,
    private val recovery: RecoveryCodeManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val extra = MutableStateFlow(Pair(pin.isSet(), null as String?))
    private val codes = MutableStateFlow<Pair<Int, List<String>?>>(0 to null)

    init { viewModelScope.launch(Dispatchers.IO) { val n = recovery.remaining(); codes.update { it.copy(first = n) } } }

    val state: StateFlow<SettingsUiState> = combine(repo.settings, extra, codes) { s, e, c -> SettingsUiState(s, e.first, e.second, c.first, c.second) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun update(block: (AppSettings) -> AppSettings) = viewModelScope.launch { repo.update(block) }

    /** Enabling the lock requires a PIN to exist: biometrics alone could leave the user locked out. */
    fun setPin(newPin: CharArray) = viewModelScope.launch {
        try {
            withContext(Dispatchers.Default) { pin.setPin(newPin) } // PBKDF2 is CPU heavy
            repo.update { it.copy(appLockEnabled = true) }
            lock.unlock()
            extra.update { true to "PIN saved. App lock is on." }
            newCodes()
        } catch (e: IllegalArgumentException) {
            extra.update { it.first to (e.message ?: "Invalid PIN") }
        } finally { newPin.fill('0') }
    }

    fun disableLock(currentPin: CharArray) = viewModelScope.launch {
        val r = withContext(Dispatchers.Default) { pin.verify(currentPin) }
        currentPin.fill('0')
        if (r == PinCheck.Ok) {
            pin.clear()
            recovery.clear(); codes.value = 0 to null
            repo.update { it.copy(appLockEnabled = false, biometricEnabled = false) }
            extra.update { false to "App lock removed" }
        } else extra.update { it.first to when (r) { is PinCheck.LockedOut -> "Too many attempts. Try again later."; PinCheck.Unrecoverable -> "PIN data is unreadable. Clear app data to reset."; else -> "Incorrect PIN" } }
    }

    /** Leaving for the system save dialog must not trigger the app lock on return. */
    fun expectExternalUi() = lock.beginExternalFlow()

    private suspend fun newCodes() {
        val list = withContext(Dispatchers.Default) { recovery.generate() } // 10 PBKDF2 hashes
        codes.value = list.size to list
    }

    /** New set replaces the old one; requires the current PIN so a briefly unattended unlocked phone cannot mint codes. */
    fun regenerateCodes(currentPin: CharArray) = viewModelScope.launch {
        val r = withContext(Dispatchers.Default) { pin.verify(currentPin) }
        currentPin.fill('0')
        if (r == PinCheck.Ok) newCodes()
        else extra.update { it.first to when (r) { is PinCheck.LockedOut -> "Too many attempts. Try again later."; PinCheck.Unrecoverable -> "PIN data is unreadable. Clear app data to reset."; else -> "Incorrect PIN" } }
    }

    fun dismissBackupCodes() { codes.update { it.first to null } }

    fun saveBackupCodes(uri: Uri) = viewModelScope.launch {
        val list = codes.value.second ?: return@launch
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val text = RecoveryCodeManager.formatForExport(list, "File Manager", Publisher.NAME)
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("no stream")
            }.isSuccess
        }
        extra.update { it.first to if (ok) "Backup codes saved" else "Could not save the file" }
    }

    fun messageShown() = extra.update { it.first to null }
}
