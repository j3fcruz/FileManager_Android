package com.patronhubdevs.filemanager.feature.browser.install

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.security.MessageDigest

sealed interface InstallOutcome {
    data class Success(val packageName: String?) : InstallOutcome
    /** [cancelled]: the user dismissed the system dialog; not an error. */
    data class Failed(val message: String, val cancelled: Boolean = false) : InstallOutcome
}

/**
 * Pure mapping from PackageInstaller status codes (values of PackageInstaller.STATUS_*; kept as literals so this is
 * JVM-testable) to user-facing outcomes, plus the certificate-fingerprint formatter shown on the APK card.
 */
object InstallStatus {
    const val SUCCESS = 0
    const val PENDING_USER_ACTION = -1
    const val FAILURE = 1
    const val BLOCKED = 2
    const val ABORTED = 3
    const val INVALID = 4
    const val CONFLICT = 5
    const val INCOMPATIBLE = 6
    const val STORAGE = 7

    fun outcome(status: Int, platformMessage: String?, packageName: String?): InstallOutcome = when (status) {
        SUCCESS -> InstallOutcome.Success(packageName)
        ABORTED -> InstallOutcome.Failed("Installation cancelled", cancelled = true)
        BLOCKED -> InstallOutcome.Failed("Installation was blocked by Android (device policy or Play Protect).")
        INVALID -> InstallOutcome.Failed("This APK is invalid or corrupt.")
        CONFLICT -> InstallOutcome.Failed("Conflicts with an installed app (different signing key or version). Uninstall the installed version first.")
        INCOMPATIBLE -> InstallOutcome.Failed("This APK is not compatible with this device.")
        STORAGE -> InstallOutcome.Failed("Not enough storage to install this app.")
        else -> InstallOutcome.Failed("Installation failed" + (platformMessage?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "."))
    }

    /** Colon-separated upper-case SHA-256, the same form apksigner / keytool print for a signing certificate. */
    fun sha256Fingerprint(certDer: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(certDer).joinToString(":") { "%02X".format(it) }
}

/** Process-wide channel from the (manifest-registered) result receiver to whichever screen is showing. */
object InstallEvents {
    private val _flow = MutableSharedFlow<InstallOutcome>(extraBufferCapacity = 8)
    val flow: SharedFlow<InstallOutcome> = _flow.asSharedFlow()
    fun emit(outcome: InstallOutcome) { _flow.tryEmit(outcome) }
}
