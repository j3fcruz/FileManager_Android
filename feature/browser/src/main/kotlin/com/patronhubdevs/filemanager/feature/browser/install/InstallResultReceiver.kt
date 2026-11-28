package com.patronhubdevs.filemanager.feature.browser.install

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/** Receives the PackageInstaller status for sessions created by [ApkInstaller]. Registered unexported in the app manifest. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Android needs the user to confirm: show its own install dialog.
            @Suppress("DEPRECATION")
            val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_INTENT)
            if (confirm == null) { InstallEvents.emit(InstallOutcome.Failed("Android did not provide an install dialog.")); return }
            try { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { InstallEvents.emit(InstallOutcome.Failed("Could not open the Android install dialog.")) }
            return
        }
        InstallEvents.emit(
            InstallStatus.outcome(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)),
        )
    }

    companion object { const val ACTION = "com.patronhubdevs.filemanager.INSTALL_RESULT" }
}
