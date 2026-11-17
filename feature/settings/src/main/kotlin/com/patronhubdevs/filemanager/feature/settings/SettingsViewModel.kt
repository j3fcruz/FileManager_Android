package com.patronhubdevs.filemanager.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.security.AppLockState
import com.patronhubdevs.filemanager.core.security.AppSettings
import com.patronhubdevs.filemanager.core.security.PinCheck
import com.patronhubdevs.filemanager.core.security.PinManager
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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

data class SettingsUiState(val settings: AppSettings = AppSettings(), val pinSet: Boolean = false, val message: String? = null)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val pin: PinManager,
    private val lock: AppLockState,
) : ViewModel() {
    private val extra = MutableStateFlow(Pair(pin.isSet(), null as String?))

    val state: StateFlow<SettingsUiState> = combine(repo.settings, extra) { s, e -> SettingsUiState(s, e.first, e.second) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun update(block: (AppSettings) -> AppSettings) = viewModelScope.launch { repo.update(block) }

    /** Enabling the lock requires a PIN to exist: biometrics alone could leave the user locked out. */
    fun setPin(newPin: CharArray) = viewModelScope.launch {
        try {
            withContext(Dispatchers.Default) { pin.setPin(newPin) } // PBKDF2 is CPU heavy
            repo.update { it.copy(appLockEnabled = true) }
            lock.unlock()
            extra.update { true to "PIN saved. App lock is on." }
        } catch (e: IllegalArgumentException) {
            extra.update { it.first to (e.message ?: "Invalid PIN") }
        } finally { newPin.fill('0') }
    }

    fun disableLock(currentPin: CharArray) = viewModelScope.launch {
        val r = withContext(Dispatchers.Default) { pin.verify(currentPin) }
        currentPin.fill('0')
        if (r == PinCheck.Ok) {
            pin.clear()
            repo.update { it.copy(appLockEnabled = false, biometricEnabled = false) }
            extra.update { false to "App lock removed" }
        } else extra.update { it.first to when (r) { is PinCheck.LockedOut -> "Too many attempts. Try again later."; PinCheck.Unrecoverable -> "PIN data is unreadable. Clear app data to reset."; else -> "Incorrect PIN" } }
    }

    fun messageShown() = extra.update { it.first to null }
}
