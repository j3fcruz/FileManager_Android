package com.patronhubdevs.filemanager

import androidx.annotation.OptIn
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import com.patronhubdevs.filemanager.feature.settings.AboutExtras
import com.patronhubdevs.filemanager.feature.settings.TechEntry

/**
 * Product-specific inputs for Settings → About (PatronHubDevs About Signature 1.1).
 *  - Build type comes from this module's BuildConfig.
 *  - Technology lists only engines whose version is read from the bundled library. smbj exposes no runtime
 *    version constant on Android, so it is intentionally not listed rather than hard-coded.
 *  - The product website is the one assigned by the publisher. It is shown as an Official Product Website
 *    link only; the app does not claim the site is online.
 */
object AppAbout {
    const val APP_NAME = "File Manager"
    const val PRODUCT_WEBSITE = "https://file-manager.patronhubdevs.com"

    // MediaLibraryInfo.VERSION is Media3 @UnstableApi; opt in on this one declaration (androidx.annotation.OptIn, not kotlin.OptIn).
    @OptIn(UnstableApi::class)
    fun extras() = AboutExtras(
        appName = APP_NAME,
        buildType = BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() },
        technology = listOf(TechEntry("Media3 / ExoPlayer (media playback)", MediaLibraryInfo.VERSION)),
        productWebsite = PRODUCT_WEBSITE,
    )
}
