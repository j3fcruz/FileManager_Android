package com.patronhubdevs.filemanager.feature.settings

import com.patronhubdevs.filemanager.feature.settings.ChangeCategory.FIXED
import com.patronhubdevs.filemanager.feature.settings.ChangeCategory.IMPROVED
import com.patronhubdevs.filemanager.feature.settings.ChangeCategory.NEW
import com.patronhubdevs.filemanager.feature.settings.ChangeCategory.SECURITY

/**
 * Version-specific release notes. Add one entry per released version (keep CHANGELOG.md in sync).
 * The About screen shows ONLY the entry that equals the installed version name: never a newer or unrelated release.
 */
object ReleaseNotesCatalog {
    val all: List<ReleaseNotes> = listOf(
        ReleaseNotes(
            "1.3.0",
            listOf(
                NEW to listOf(
                    "Install APK files from inside File Manager: tap an APK, review its name, package, version and signing-certificate fingerprint, then tap Install. Works for files on device storage, SD/SAF folders and SMB shares.",
                    "After a successful install, tap Open to launch the new app.",
                ),
                SECURITY to listOf(
                    "Nothing installs silently: Android's own install dialog always asks you to confirm, and installs from File Manager must first be allowed in Android settings (Install unknown apps).",
                ),
                IMPROVED to listOf(
                    "Clear messages for blocked, incompatible, conflicting-signature, corrupt or out-of-storage installs.",
                    "Leaving File Manager for the Android install screens no longer triggers the app lock on return.",
                ),
            ),
        ),
        ReleaseNotes(
            "1.2.0",
            listOf(
                NEW to listOf(
                    "Forgot your PIN? Reset it with one of 10 single-use backup codes, created when you set a PIN and replaceable any time in Settings → Security → Backup codes.",
                    "Redesigned unlock screen with the File Manager logo, show/hide PIN and a biometrics button.",
                ),
                SECURITY to listOf(
                    "Backup codes are stored only as salted PBKDF2 hashes in a device-key-encrypted record, with attempt limiting and escalating lockout.",
                ),
                FIXED to listOf(
                    "Adding or exporting a file in the Private folder (and Network upload/download) no longer sends you back to the unlock screen.",
                    "Media preview opt-in and two Windows-only test issues fixed.",
                ),
            ),
        ),
        ReleaseNotes(
            "1.1.2",
            listOf(
                NEW to listOf(
                    "New app icon: a folder protected by a shield, with a themed (monochrome) version for Android 13+.",
                ),
                IMPROVED to listOf(
                    "The app is now named File Manager everywhere it is shown: launcher, Home, lock prompt and About.",
                ),
            ),
        ),
        ReleaseNotes(
            "1.1.1",
            listOf(
                NEW to listOf(
                    "Official PatronHubDevs About screen: application, device and technology details, release notes for your installed version, and the official product and publisher websites.",
                ),
                IMPROVED to listOf(
                    "About shows the real build type and Android version, and works fully offline.",
                ),
            ),
        ),
        ReleaseNotes(
            "1.1.0",
            listOf(
                NEW to listOf(
                    "Optional All files access for browsing your whole shared storage, with folder access (SAF) always available as the fallback.",
                    "Storage access screen: full access status, folders, SD card and USB OTG.",
                    "About section with version, build, package and device information.",
                ),
                IMPROVED to listOf(
                    "Folders Android blocks (Android/data, Android/obb) now show an explanation instead of looking empty.",
                    "Permission state is re-checked every time you return to the app.",
                ),
                FIXED to listOf(
                    "Changing a setting for the first time no longer switches dynamic color on by accident.",
                ),
                SECURITY to listOf(
                    "All files access is optional, is never requested automatically, and is never asked for twice.",
                ),
            ),
        ),
        ReleaseNotes(
            "1.0.0",
            listOf(
                NEW to listOf(
                    "File browser with list and grid views, selection, copy, move, rename and trash.",
                    "Safe ZIP create and extract, encrypted private folder, SMB connections, app lock.",
                ),
            ),
        ),
    )

    /** Exact match only. Returns null when there are no notes for [versionName]. */
    fun forVersion(versionName: String): ReleaseNotes? = all.firstOrNull { it.version == versionName }
}
