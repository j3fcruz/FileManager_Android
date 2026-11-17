package com.patronhubdevs.filemanager

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.filemanager.core.designsystem.FileGridItem
import com.patronhubdevs.filemanager.core.designsystem.FileListItem
import com.patronhubdevs.filemanager.core.designsystem.PatronHubTheme
import com.patronhubdevs.filemanager.feature.browser.SelectionState
import com.patronhubdevs.filemanager.feature.browser.TapAction
import com.patronhubdevs.filemanager.feature.browser.tapAction
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the REAL FileListItem / FileGridItem composables with the REAL SelectionState and the same
 * wiring BrowserScreen uses (long-press -> select, checkbox -> setChecked, tap -> tapAction).
 * Needs an emulator/device: `./gradlew :app:connectedDebugAndroidTest`. Not run in the authoring sandbox.
 */
@RunWith(AndroidJUnit4::class)
class SelectionGestureTest {
    @get:Rule val rule = createComposeRule()
    private val opened = mutableListOf<String>()

    @Composable
    private fun Host(startGrid: Boolean) {
        var sel by remember { mutableStateOf(SelectionState()) }
        var grid by remember { mutableStateOf(startGrid) }
        PatronHubTheme {
            Column {
                Text("count=${sel.count}", Modifier.testTag("count"))
                Button(onClick = { grid = !grid }, modifier = Modifier.testTag("switch")) { Text("switch") }
                listOf("a.txt" to false, "b.txt" to false, "folder" to true).forEach { (name, dir) ->
                    val onTap = {
                        when (tapAction(sel.isActive, dir, isZip = false)) {
                            TapAction.ToggleSelection -> sel = sel.toggle(name)
                            else -> opened += name
                        }
                    }
                    if (grid) FileGridItem(
                        title = name, isFolder = dir, selected = sel.isSelected(name),
                        onClick = onTap, onLongClick = { sel = sel.select(name) }, onCheckedChange = { sel = sel.setChecked(name, it) },
                        thumbnail = { Box(Modifier.size(72.dp)) },
                    ) else FileListItem(
                        title = name, subtitle = "x", icon = Icons.Outlined.Folder, selected = sel.isSelected(name),
                        favorite = false, isFolder = dir,
                        onClick = onTap, onLongClick = { sel = sel.select(name) }, onCheckedChange = { sel = sel.setChecked(name, it) },
                    )
                }
            }
        }
    }

    private fun row(name: String, dir: Boolean = false) = rule.onNodeWithContentDescription("${if (dir) "Folder" else "File"} $name", substring = true)
    private fun count(n: Int) = rule.onNodeWithTag("count").assertTextEquals("count=$n")

    private fun longPressSelects(grid: Boolean) {
        rule.setContent { Host(grid) }
        count(0)
        row("b.txt").performTouchInput { longClick() }
        count(1)
        rule.onAllNodes(isToggleable())[1].assertIsOn()
        rule.onAllNodes(isToggleable())[0].assertIsOff()
        assertEquals("long-press must not open anything", emptyList<String>(), opened)
    }

    @Test fun listLongPressSelectsPressedItem() = longPressSelects(grid = false)
    @Test fun gridLongPressSelectsPressedItem() = longPressSelects(grid = true)

    private fun checkboxTogglesWithoutOpening(grid: Boolean) {
        rule.setContent { Host(grid) }
        rule.onAllNodes(isToggleable())[0].performClick(); count(1)
        rule.onAllNodes(isToggleable())[2].performClick(); count(2)        // mixed file + folder
        rule.onAllNodes(isToggleable())[0].performClick(); count(1)        // untick
        assertEquals("checkbox must never open an item", emptyList<String>(), opened)
    }

    @Test fun listCheckboxSelectsAndDeselects() = checkboxTogglesWithoutOpening(grid = false)
    @Test fun gridCheckboxSelectsAndDeselects() = checkboxTogglesWithoutOpening(grid = true)

    @Test fun tapOpensOutsideSelectionAndTogglesInside() {
        rule.setContent { Host(startGrid = false) }
        row("a.txt").performClick()
        row("folder", dir = true).performClick()
        assertEquals(listOf("a.txt", "folder"), opened)
        row("b.txt").performTouchInput { longClick() }
        row("a.txt").performClick(); count(2)                              // toggles, does not open
        assertEquals(listOf("a.txt", "folder"), opened)
    }

    @Test fun selectionSurvivesSwitchingBetweenListAndGrid() {
        rule.setContent { Host(startGrid = false) }
        row("a.txt").performTouchInput { longClick() }
        rule.onAllNodes(isToggleable())[2].performClick()
        count(2)
        rule.onNodeWithTag("switch").performClick()                        // list -> grid
        count(2)
        rule.onAllNodes(isToggleable())[0].assertIsOn()
        rule.onAllNodes(isToggleable())[1].assertIsOff()
        rule.onAllNodes(isToggleable())[2].assertIsOn()
        rule.onNodeWithTag("switch").performClick()                        // and back
        count(2)
    }
}
