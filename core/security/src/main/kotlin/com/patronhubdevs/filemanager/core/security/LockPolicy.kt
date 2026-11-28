package com.patronhubdevs.filemanager.core.security

/**
 * Pure decision logic for the PIN lock screen, kept out of the ViewModel so it can be unit tested.
 * Fail closed: only a verified PIN ([PinCheck.Ok]) unlocks. A missing or unreadable PIN record never does.
 */
object LockPolicy {
    fun unlocks(result: PinCheck): Boolean = result is PinCheck.Ok

    /** User-facing message for a result that did not unlock. Empty for [PinCheck.Ok]. */
    fun message(result: PinCheck): String = when (result) {
        PinCheck.Ok -> ""
        is PinCheck.Wrong -> "Incorrect PIN. ${result.attemptsLeftBeforeLockout} attempt(s) before a delay."
        is PinCheck.LockedOut -> "Locked. Try again in ${(result.retryAfterMillis / 1000) + 1}s."
        PinCheck.Unrecoverable -> "PIN data is unreadable (security key changed). Clear app data to reset."
        PinCheck.NotSet -> "App lock is on but no PIN is set. Clear app data to reset."
    }

    /** Message for a failed PIN reset with a backup code. Empty for [RecoveryCheck.Ok]. Never reveals whether a code was used before. */
    fun recoveryMessage(result: RecoveryCheck): String = when (result) {
        is RecoveryCheck.Ok -> ""
        is RecoveryCheck.Wrong -> "Invalid backup code. ${result.attemptsLeftBeforeLockout} attempt(s) before a delay."
        is RecoveryCheck.LockedOut -> "Too many attempts. Try again in ${(result.retryAfterMillis / 1000) + 1}s."
        RecoveryCheck.NotSet -> "No backup codes exist for this app. Clear app data to reset (Private folder files will be lost)."
        RecoveryCheck.Unrecoverable -> "Backup codes are unreadable (security key changed). Clear app data to reset."
    }
}
