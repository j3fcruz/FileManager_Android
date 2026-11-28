package com.patronhubdevs.filemanager.feature.settings

import android.content.Context
import android.os.Build

/** Reads the installed app's real metadata. [buildType] comes from the app module's BuildConfig. */
fun readAppInfo(context: Context, buildType: String = ""): AppInfo {
    val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    val code = when {
        info == null -> 0L
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> info.longVersionCode
        else -> @Suppress("DEPRECATION") info.versionCode.toLong()
    }
    return AppInfo(
        versionName = info?.versionName ?: "unknown",
        versionCode = code,
        packageName = context.packageName,
        buildType = buildType,
        androidRelease = Build.VERSION.RELEASE ?: "?",
        sdk = Build.VERSION.SDK_INT,
        device = listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }.joinToString(" "),
    )
}
