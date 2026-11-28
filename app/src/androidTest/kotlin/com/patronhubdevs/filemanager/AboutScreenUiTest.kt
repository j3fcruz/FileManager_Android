package com.patronhubdevs.filemanager

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.filemanager.core.designsystem.PatronHubTheme
import com.patronhubdevs.filemanager.core.designsystem.ThemeMode
import com.patronhubdevs.filemanager.feature.settings.AboutContent
import com.patronhubdevs.filemanager.feature.settings.AboutExtras
import com.patronhubdevs.filemanager.feature.settings.AppInfo
import com.patronhubdevs.filemanager.feature.settings.ReleaseNotesCatalog
import com.patronhubdevs.filemanager.feature.settings.TechEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Settings -> About content, rendered in light and dark themes with no network involved.
 * Written for `./gradlew :app:connectedDebugAndroidTest`; NOT executed in the authoring sandbox.
 */
@RunWith(AndroidJUnit4::class)
class AboutScreenUiTest {
    @get:Rule val rule = createComposeRule()

    private val info = AppInfo("1.3.0", 6, "com.patronhubdevs.filemanager.debug", "Debug", "14", 34, "Test Device")
    private val extras = AboutExtras("File Manager", "Debug", listOf(TechEntry("Media3 / ExoPlayer (media playback)", "1.5.0")), "https://file-manager.patronhubdevs.com")
    private val opened = mutableListOf<String>()
    private val copied = mutableListOf<String>()

    private fun show(mode: ThemeMode, e: AboutExtras = extras, i: AppInfo = info) = rule.setContent {
        PatronHubTheme(mode = mode, dynamicColor = false) {
            AboutContent(i, e, ReleaseNotesCatalog.forVersion(i.versionName), 2031, SnackbarHostState(), onBack = {}, onOpenUrl = { opened += it }, onCopy = { copied += it })
        }
    }

    private fun assertEverything() {
        rule.onNodeWithTag("about_version").assertTextContains("1.3.0", substring = true)
        rule.onNodeWithTag("about_build").assertTextContains("3", substring = true)
        rule.onNodeWithText("PatronHubDevs IT Services").performScrollTo()
        rule.onNodeWithText("com.patronhubdevs.filemanager.debug").assertExists()
        rule.onNodeWithText("Android 14 (API 34)").assertExists()
        rule.onNodeWithText("Version 1.5.0").assertExists()
        rule.onNodeWithTag("about_copyright").performScrollTo().assertTextContains("© 2031 PatronHubDevs IT Services. All rights reserved.")
    }

    @Test fun light_theme_shows_all_sections() { show(ThemeMode.LIGHT); assertEverything() }
    @Test fun dark_theme_shows_all_sections() { show(ThemeMode.DARK); assertEverything() }

    @Test fun links_open_the_exact_https_urls_and_are_distinct() {
        show(ThemeMode.LIGHT)
        rule.onNodeWithTag("about_product_link").performScrollTo().performClick()
        rule.onNodeWithTag("about_publisher_link").performScrollTo().performClick()
        assertEquals(listOf("https://file-manager.patronhubdevs.com", "https://patronhubdevs.com"), opened)
        rule.onNodeWithText("Official Product Website").assertExists()
        rule.onNodeWithText("Official Website").assertExists()
    }

    @Test fun product_website_is_omitted_when_not_assigned() {
        show(ThemeMode.LIGHT, e = extras.copy(productWebsite = null))
        rule.onNodeWithText("Official Product Website").assertDoesNotExist()
        rule.onNodeWithText("Official Website").assertExists()
    }

    @Test fun unsafe_product_url_is_not_shown() {
        show(ThemeMode.LIGHT, e = extras.copy(productWebsite = "http://file-manager.patronhubdevs.com"))
        rule.onNodeWithText("Official Product Website").assertDoesNotExist()
    }

    @Test fun whats_new_shows_only_the_installed_version() {
        show(ThemeMode.LIGHT)
        rule.onNodeWithText("What's new in 1.3.0").assertExists()
        rule.onNodeWithText("File browser with list and grid views, selection, copy, move, rename and trash.").assertDoesNotExist() // 1.0.0 note
    }

    @Test fun unknown_version_says_no_release_notes_instead_of_showing_another_release() {
        show(ThemeMode.LIGHT, i = info.copy(versionName = "9.9.9"))
        rule.onNodeWithText("No release notes").assertExists()
    }

    @Test fun technology_section_is_omitted_when_empty() {
        show(ThemeMode.LIGHT, e = extras.copy(technology = emptyList()))
        rule.onNodeWithText("Technology").assertDoesNotExist()
    }

    @Test fun copy_app_info_copies_real_values() {
        show(ThemeMode.LIGHT)
        rule.onNodeWithText("Copy app info").performScrollTo().performClick()
        assertEquals(1, copied.size)
        assert(copied[0].contains("Version: 1.3.0 (build 6, Debug)"))
    }
}
