package com.patronhubdevs.filemanager.core.filesystem.fullaccess

/**
 * Pure (Android-free, unit-testable) rules about what Android lets a file manager do.
 *
 * Nothing here tries to get around a restriction. It only decides which message the user should see
 * instead of a misleading "This folder is empty".
 */
object StoragePolicy {

    enum class Restriction {
        /** No known platform restriction for this path. */
        NONE,

        /** Another app's private directory under Android/data or Android/obb; Android blocks it on this API level. */
        BLOCKED_APP_DIR,

        /** Likely blocked: depends on the OS version/vendor. Try it, but explain if it fails or lists empty. */
        LIKELY_BLOCKED_APP_DIR,
    }

    const val API_R = 30
    const val API_TIRAMISU = 33

    /**
     * @param path absolute filesystem path (separators are normalised)
     * @param ownPackage this app's package; its own Android/data/<pkg> folder is always accessible
     * @param sdkInt Build.VERSION.SDK_INT
     */
    fun restriction(path: String, ownPackage: String, sdkInt: Int): Restriction {
        if (sdkInt < API_R) return Restriction.NONE // legacy storage permission covers Android/data
        val seg = segments(path)
        val i = androidDirIndex(seg)
        if (i < 0 || i + 1 >= seg.size) return Restriction.NONE
        val kind = seg[i + 1]
        val isData = kind.equals("data", ignoreCase = true)
        val isObb = kind.equals("obb", ignoreCase = true)
        if (!isData && !isObb) return Restriction.NONE
        // Own app-specific folder is always allowed.
        if (i + 2 < seg.size && seg[i + 2] == ownPackage) return Restriction.NONE
        return if (sdkInt >= API_TIRAMISU) Restriction.BLOCKED_APP_DIR else Restriction.LIKELY_BLOCKED_APP_DIR
    }

    fun isAppDataOrObb(path: String): Boolean {
        val seg = segments(path)
        val i = androidDirIndex(seg)
        return i >= 0 && i + 1 < seg.size && (seg[i + 1].equals("data", true) || seg[i + 1].equals("obb", true))
    }

    private fun segments(path: String) = path.replace('\\', '/').split('/').filter { it.isNotEmpty() }

    /**
     * Index of the "Android" directory only when it sits directly at a volume root. A user folder that merely
     * happens to be called Android/data (e.g. Documents/Android/data) is NOT restricted.
     */
    private fun androidDirIndex(seg: List<String>): Int {
        val rootLen = volumeRootLength(seg)
        return if (rootLen >= 0 && rootLen < seg.size && seg[rootLen].equals("Android", ignoreCase = true)) rootLen else -1
    }

    /** Number of leading segments that form a volume root, or -1 if the path is not under a known root shape. */
    private fun volumeRootLength(s: List<String>): Int {
        fun digits(x: String) = x.isNotEmpty() && x.all { it.isDigit() }
        return when {
            s.size >= 3 && s[0] == "storage" && s[1] == "emulated" && digits(s[2]) -> 3
            s.size >= 3 && s[0] == "storage" && s[1] == "self" && s[2] == "primary" -> 3
            s.size >= 2 && s[0] == "storage" && s[1] != "emulated" && s[1] != "self" -> 2
            s.size >= 2 && s[0] == "mnt" && s[1] == "sdcard" -> 2
            s.size >= 4 && s[0] == "mnt" && s[1] == "user" && digits(s[2]) && s[3] == "primary" -> 4
            s.size >= 3 && s[0] == "data" && s[1] == "media" && digits(s[2]) -> 3
            s.isNotEmpty() && (s[0] == "sdcard" || s[0] == "storage") -> 1
            else -> -1
        }
    }

    const val RESTRICTED_MESSAGE =
        "Android does not let file managers open other apps' folders under Android/data or Android/obb on this " +
            "version of Android, even with All files access. This app does not try to bypass that."
}

/** What the permission machinery decided after re-reading the OS state. */
enum class AccessEvent { NONE, JUST_GRANTED, REVOKED }

/**
 * Pure decision rules for the All files access prompt and for detecting revocation.
 * `everGranted` is the last state this app observed and persisted; `promptShown` is set the first time
 * the onboarding screen is displayed, so a user who declined is never auto-prompted again.
 */
object AllFilesPolicy {
    fun event(everGranted: Boolean, grantedNow: Boolean): AccessEvent = when {
        grantedNow && !everGranted -> AccessEvent.JUST_GRANTED
        !grantedNow && everGranted -> AccessEvent.REVOKED
        else -> AccessEvent.NONE
    }

    fun shouldShowOnboarding(grantedNow: Boolean, promptShown: Boolean): Boolean = !grantedNow && !promptShown

    /** True when a volume can be opened by direct path (full access + a readable root), else the SAF flow is used. */
    fun useDirectPath(grantedNow: Boolean, hasRoot: Boolean, mounted: Boolean): Boolean = grantedNow && hasRoot && mounted
}
