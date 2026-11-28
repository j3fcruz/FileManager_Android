package com.patronhubdevs.filemanager.feature.settings

import java.net.URI

/**
 * PatronHubDevs Official Android About Signature (standard 1.1): pure, Android-free models so the rules
 * (links, copyright, changelog mapping) are unit-testable. Every runtime value is supplied by the caller from
 * the real source (PackageManager, BuildConfig, Build.VERSION, the bundled library).
 */
object Publisher {
    const val NAME = "PatronHubDevs IT Services"
}

object AboutLinks {
    const val PUBLISHER_LABEL = "Official Website"
    const val PUBLISHER_URL = "https://patronhubdevs.com"
    const val PRODUCT_LABEL = "Official Product Website"

    /** HTTPS only, a real host, and no embedded credentials (blocks `https://user:pw@host` and look-alike tricks). */
    fun isSafeHttps(url: String): Boolean {
        if (url.any { it.isWhitespace() }) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
    }
}

object Copyright {
    fun text(year: Int) = "© $year ${Publisher.NAME}. All rights reserved."
}

/** Facts read at runtime from the installed app and device. */
data class AppInfo(
    val versionName: String,
    val versionCode: Long,
    val packageName: String,
    val buildType: String,
    val androidRelease: String,
    val sdk: Int,
    val device: String = "",
) {
    /** Plain text for the "Copy app info" action. No personal data and no file names. */
    fun asText(appName: String): String = buildString {
        appendLine(appName)
        appendLine("Publisher: ${Publisher.NAME}")
        appendLine("Version: $versionName (build $versionCode, $buildType)")
        appendLine("Package: $packageName")
        if (device.isNotBlank()) appendLine("Device: $device")
        append("Android: $androidRelease (API $sdk)")
    }
}

/** An embedded engine whose [version] was read from the actual bundled library. */
data class TechEntry(val label: String, val version: String)

/** Product-specific values supplied by the app module. [productWebsite] is null until a URL is assigned. */
data class AboutExtras(
    val appName: String,
    val buildType: String,
    val technology: List<TechEntry> = emptyList(),
    val productWebsite: String? = null,
)

enum class ChangeCategory(val title: String) {
    NEW("New features"),
    IMPROVED("Improvements"),
    FIXED("Bug fixes"),
    PERFORMANCE("Performance"),
    SECURITY("Security"),
}

data class ReleaseNotes(val version: String, val sections: List<Pair<ChangeCategory, List<String>>>) {
    init { require(sections.all { it.second.isNotEmpty() }) { "empty section in $version" } }
}

/** Dotted numeric version -> comparable list (1.10.0 > 1.9.0). Non-numeric parts count as 0. */
fun parseVersion(v: String): List<Int> = v.substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }

fun compareVersions(a: String, b: String): Int {
    val x = parseVersion(a); val y = parseVersion(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    return 0
}
