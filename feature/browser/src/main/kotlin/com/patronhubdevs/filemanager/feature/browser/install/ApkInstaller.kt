package com.patronhubdevs.filemanager.feature.browser.install

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.patronhubdevs.filemanager.core.filesystem.BackendRouter
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.security.AppLockState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Installs an APK the user explicitly chose, through the system PackageInstaller (the user always sees and confirms
 * Android's own install dialog; nothing is silent). The APK is streamed from whichever backend holds it (local, SAF,
 * SMB), so no cache copy is needed. The outcome is delivered to [InstallEvents] by [InstallResultReceiver].
 */
@Singleton
class ApkInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val router: BackendRouter,
    private val lock: AppLockState,
) {
    /** "Install unknown apps" for this app (Settings > Apps > File Manager). Granted by the user, never by us. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun permissionSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Leaving for Android Settings / the install dialog must not trigger the app lock on return. */
    fun expectExternalUi() = lock.beginExternalFlow()

    suspend fun install(ref: FileRef, sizeBytes: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                if (sizeBytes > 0) setSize(sizeBytes)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
            val id = installer.createSession(params)
            var committed = false
            try {
                installer.openSession(id).use { session ->
                    session.openWrite("base.apk", 0, -1).use { out ->
                        router.backendFor(ref).openInput(ref).use { it.copyTo(out, 64 * 1024) }
                        session.fsync(out)
                    }
                    val intent = Intent(context, InstallResultReceiver::class.java).setAction(InstallResultReceiver.ACTION)
                    // Must be mutable: the system adds the status extras. Explicit component, so it cannot be hijacked.
                    val pi = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    lock.beginExternalFlow()
                    session.commit(pi.intentSender)
                    committed = true
                }
            } finally {
                if (!committed) runCatching { installer.abandonSession(id) }
            }
        }
    }
}
