package com.patronhubdevs.filemanager.core.security

sealed interface PinResetResult {
    /** PIN replaced; the backup code used is now spent. */
    data class Done(val backupCodesLeft: Int) : PinResetResult
    /** New PIN rejected before any code was consumed. */
    data class InvalidPin(val reason: String) : PinResetResult
    data class Rejected(val check: RecoveryCheck) : PinResetResult
}

/**
 * "Forgot PIN" flow: a valid, unused backup code authorises choosing a new PIN.
 * Order matters: (1) validate the new PIN so a typo never burns a code, (2) verify+consume the code,
 * (3) set the PIN. Setting a PIN also clears the PIN failure counter / lockout.
 */
class PinReset(private val pin: PinManager, private val recovery: RecoveryCodeManager) {
    fun reset(code: CharArray, newPin: CharArray): PinResetResult {
        if (newPin.size !in 4..12 || !newPin.all { it.isDigit() }) return PinResetResult.InvalidPin("PIN must be 4-12 digits")
        return when (val r = recovery.verifyAndConsume(code)) {
            is RecoveryCheck.Ok -> { pin.setPin(newPin); PinResetResult.Done(r.remaining) }
            else -> PinResetResult.Rejected(r)
        }
    }
}
