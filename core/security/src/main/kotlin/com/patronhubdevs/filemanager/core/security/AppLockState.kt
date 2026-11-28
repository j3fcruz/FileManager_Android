package com.patronhubdevs.filemanager.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

    private var externalUntil: Long = 0

    /**
     * Call right before launching a system UI the user must leave the app for (file picker, save dialog).
     * The resulting background/foreground round-trip will NOT relock, once, if the user is back within
     * [graceMs]. Bounded so abandoning the picker (home button, phone left alone) still relocks normally.
     */
    fun beginExternalFlow(graceMs: Long = EXTERNAL_FLOW_GRACE_MS) { externalUntil = clock() + graceMs }

    fun onForegrounded(lockEnabled: Boolean, timeoutSeconds: Long) {
        if (!lockEnabled) { _locked.value = false; return }
        val until = externalUntil
        externalUntil = 0 // single use
        if (until != 0L && clock() <= until) { backgroundedAt = 0; return }
        if (backgroundedAt != 0L && clock() - backgroundedAt >= timeoutSeconds * 1000) _locked.value = true
    }

    companion object { const val EXTERNAL_FLOW_GRACE_MS = 3 * 60 * 1000L }
}
