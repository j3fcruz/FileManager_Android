package com.patronhubdevs.filemanager

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.filemanager.core.designsystem.ConfirmDialog
import com.patronhubdevs.filemanager.core.designsystem.EmptyState
import com.patronhubdevs.filemanager.core.designsystem.ErrorState
import com.patronhubdevs.filemanager.core.designsystem.PatronHubTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun emptyState_showsTitleAndMessage() {
        rule.setContent { PatronHubTheme { EmptyState("This folder is empty", "Use + to create") } }
        rule.onNodeWithText("This folder is empty").assertIsDisplayed()
        rule.onNodeWithText("Use + to create").assertIsDisplayed()
    }

    @Test fun errorState_retryInvokesCallback() {
        var retried = 0
        rule.setContent { PatronHubTheme { ErrorState("Permission denied", onRetry = { retried++ }) } }
        rule.onNodeWithText("Permission denied").assertIsDisplayed()
        rule.onNodeWithText("Retry").performClick()
        assertEquals(1, retried)
    }

    @Test fun confirmDialog_confirmAndCancelAreDistinct() {
        var confirmed = 0; var dismissed = 0
        rule.setContent { PatronHubTheme { ConfirmDialog("Delete permanently?", "Cannot be undone", "Delete", true, { confirmed++ }, { dismissed++ }) } }
        rule.onNodeWithText("Delete permanently?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(0, confirmed); assertEquals(1, dismissed)
        rule.onNodeWithText("Delete").performClick()
        assertEquals(1, confirmed)
    }
}
