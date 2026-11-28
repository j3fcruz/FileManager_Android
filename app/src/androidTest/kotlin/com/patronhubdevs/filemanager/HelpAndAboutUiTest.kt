package com.patronhubdevs.filemanager

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertWidthIsAtMost
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.PatronHubTheme
import com.patronhubdevs.filemanager.core.designsystem.ThemeMode
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import com.patronhubdevs.filemanager.feature.home.HowToHint
import com.patronhubdevs.filemanager.feature.settings.HelpAndAboutGroup
import com.patronhubdevs.filemanager.feature.settings.HowToContent
import com.patronhubdevs.filemanager.feature.settings.HowToScreen
import com.patronhubdevs.filemanager.feature.settings.openHttpsUrl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Help & about: Settings group, How to use screen, first-run hint, support-link validation, themes, wide layout.
 * Written for `./gradlew :app:connectedDebugAndroidTest`; NOT executed in the authoring sandbox.
 * Not covered here (needs Hilt test wiring): the full Settings/Home screens and AppNavHost (bottom bar and rail).
 */
@RunWith(AndroidJUnit4::class)
class HelpAndAboutUiTest {
    @get:Rule val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun group(mode: ThemeMode, showSupport: Boolean = true) = rule.setContent {
        PatronHubTheme(mode = mode, dynamicColor = false) {
            HelpAndAboutGroup("Version 1.3.0 (build 6) · PatronHubDevs IT Services", showSupport, { calls += "howto" }, { calls += "support" }, { calls += "about" })
        }
    }

    @Test fun settings_shows_all_three_rows_in_light_and_dark() {
        for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            calls.clear()
            group(m)
            rule.onNodeWithText("Help & about").assertExists()
            rule.onNodeWithTag("settings_howto").assertIsDisplayed()
            rule.onNodeWithTag("settings_support").assertIsDisplayed()
            rule.onNodeWithTag("settings_about").assertIsDisplayed()
            rule.onNodeWithText("How to use").assertExists()
            rule.onNodeWithText("Help / Contact support").assertExists()
            rule.onNodeWithText("About").assertExists()
            rule.onNodeWithText("Version 1.3.0 (build 6) · PatronHubDevs IT Services").assertExists()
        }
    }

    @Test fun each_row_fires_its_own_action() {
        group(ThemeMode.LIGHT)
        rule.onNodeWithTag("settings_howto").performClick()
        rule.onNodeWithTag("settings_support").performClick()
        rule.onNodeWithTag("settings_about").performClick()
        assertEquals(listOf("howto", "support", "about"), calls)
    }

    @Test fun support_row_can_be_hidden_when_no_url() {
        group(ThemeMode.LIGHT, showSupport = false)
        rule.onNodeWithTag("settings_support").assertDoesNotExist()
        rule.onNodeWithTag("settings_howto").assertExists()
    }

    @Test fun how_to_screen_lists_every_section_and_back_works() {
        var backs = 0
        rule.setContent { PatronHubTheme(mode = ThemeMode.DARK, dynamicColor = false) { HowToScreen(onBack = { backs++ }) } }
        rule.onNodeWithText("How to use").assertExists()
        HowToContent.sections.forEach { sec ->
            rule.onNodeWithText(sec.title).assertExists() // LazyColumn: first screenful; the rest is covered by the JVM content test
        }
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test fun how_to_content_is_width_capped_on_a_wide_window() {
        rule.setContent {
            PatronHubTheme(mode = ThemeMode.LIGHT, dynamicColor = false) { Box(Modifier.width(1000.dp)) { HowToScreen(onBack = {}) } }
        }
        rule.onNodeWithTag("howto_list").assertWidthIsAtMost(Dimens.contentMaxWidth)
    }

    @Test fun hint_shows_text_and_both_actions() {
        var opened = 0; var dismissed = 0
        rule.setContent { PatronHubTheme(mode = ThemeMode.LIGHT, dynamicColor = false) { HowToHint(onOpen = { opened++ }, onDismiss = { dismissed++ }) } }
        rule.onNodeWithTag("howto_hint").assertIsDisplayed()
        rule.onNodeWithText("You can open How to use any time from Settings.").assertExists()
        rule.onNodeWithText("How to use").performClick()
        rule.onNodeWithText("Dismiss").performClick()
        assertEquals(1, opened); assertEquals(1, dismissed)
    }

    @Test fun hint_renders_in_dark_theme() {
        rule.setContent { PatronHubTheme(mode = ThemeMode.DARK, dynamicColor = false) { HowToHint(onOpen = {}, onDismiss = {}) } }
        rule.onNodeWithTag("howto_hint").assertIsDisplayed()
    }

    @Test fun support_link_rejects_non_https_without_launching_anything() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(openHttpsUrl(ctx, "http://file-manager.patronhubdevs.com"))
        assertFalse(openHttpsUrl(ctx, "javascript:alert(1)"))
        assertFalse(openHttpsUrl(ctx, "file:///sdcard/x"))
    }

    @Test fun dismissal_is_stored_and_never_reverts() = runBlocking {
        val repo = SettingsRepository(ApplicationProvider.getApplicationContext<Context>())
        repo.dismissHowToHint()
        assertTrue(repo.howToHintDismissed.first())
        repo.dismissHowToHint() // idempotent
        // A fresh repository instance reads the same DataStore file, which is what a restarted process does.
        assertTrue(SettingsRepository(ApplicationProvider.getApplicationContext<Context>()).howToHintDismissed.first())
    }
}
