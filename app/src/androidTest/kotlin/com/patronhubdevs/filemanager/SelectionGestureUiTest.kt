package com.patronhubdevs.filemanager

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.filemanager.core.designsystem.FileGridItem
import com.patronhubdevs.filemanager.core.designsystem.FileListItem
import com.patronhubdevs.filemanager.core.designsystem.PatronHubTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real gesture tests for the shared row/grid components (not run in the authoring sandbox: needs a
 * device/emulator). They pin the contract the browser relies on: long-press, checkbox and tap are
 * three independent events and never trigger each other.
 */
@RunWith(AndroidJUnit4::class)
class SelectionGestureUiTest {
    @get:Rule val rule = createComposeRule()

    private class Counts { var click = 0; var long = 0; val checked = mutableListOf<Boolean>() }

    private fun setList(c: Counts, selected: Boolean = false) = rule.setContent {
        PatronHubTheme {
            FileListItem(
                title = "a.txt", subtitle = "TXT · 1 KB", icon = Icons.Outlined.Description, selected = selected, favorite = false, isFolder = false,
                onClick = { c.click++ }, onLongClick = { c.long++ }, onCheckedChange = { c.checked += it },
            )
        }
    }

    private fun setGrid(c: Counts, selected: Boolean = false) = rule.setContent {
        PatronHubTheme {
            FileGridItem(
                title = "a.txt", isFolder = false, selected = selected,
                onClick = { c.click++ }, onLongClick = { c.long++ }, onCheckedChange = { c.checked += it },
                thumbnail = { Box(Modifier.size(72.dp)) },
            )
        }
    }

    @Test fun list_longPress_firesOnlyLongClick() {
        val c = Counts(); setList(c)
        rule.onNodeWithContentDescription("File a.txt").performTouchInput { longClick() }
        assertEquals(1, c.long); assertEquals(0, c.click); assertEquals(0, c.checked.size)
    }

    @Test fun list_tap_firesOnlyClick() {
        val c = Counts(); setList(c)
        rule.onNodeWithContentDescription("File a.txt").performClick()
        assertEquals(1, c.click); assertEquals(0, c.long); assertEquals(0, c.checked.size)
    }

    @Test fun list_checkbox_togglesWithoutOpeningOrLongPress() {
        val c = Counts(); setList(c)
        rule.onNode(isToggleable()).performClick()
        assertEquals(listOf(true), c.checked); assertEquals(0, c.click); assertEquals(0, c.long)
    }

    @Test fun list_checkedCheckbox_reportsUntick() {
        val c = Counts(); setList(c, selected = true)
        rule.onNode(isToggleable()).performClick()
        assertEquals(listOf(false), c.checked); assertEquals(0, c.click)
    }

    @Test fun grid_longPress_checkbox_tap_areIndependent() {
        val c = Counts(); setGrid(c)
        rule.onNodeWithContentDescription("File a.txt").performTouchInput { longClick() }
        assertEquals(1, c.long); assertEquals(0, c.click)
        rule.onNode(isToggleable()).performClick()
        assertEquals(listOf(true), c.checked); assertEquals(0, c.click); assertEquals(1, c.long)
        rule.onNodeWithContentDescription("File a.txt").performClick()
        assertEquals(1, c.click)
    }
}
