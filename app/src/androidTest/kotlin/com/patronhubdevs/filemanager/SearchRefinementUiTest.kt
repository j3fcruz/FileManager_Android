package com.patronhubdevs.filemanager

import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patronhubdevs.filemanager.core.designsystem.AccentRole
import com.patronhubdevs.filemanager.core.designsystem.PatronHubTheme
import com.patronhubdevs.filemanager.core.designsystem.ThemeMode
import com.patronhubdevs.filemanager.core.designsystem.typeAccent
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.SearchRefiner
import com.patronhubdevs.filemanager.core.filesystem.SearchSort
import com.patronhubdevs.filemanager.core.filesystem.TypeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Filter-chip interaction wired to the real [SearchRefiner], plus accent-token checks.
 * Written for `./gradlew :app:connectedDebugAndroidTest`; NOT executed in the authoring sandbox.
 * (The full SearchScreen needs Hilt; the ViewModel logic is covered by JVM tests.)
 */
@RunWith(AndroidJUnit4::class)
class SearchRefinementUiTest {
    @get:Rule val rule = createComposeRule()

    private fun f(n: String) = FileItem(FileRef("/x/$n"), n, false, 1, 0, null)
    private val items = listOf(f("a.jpg"), f("b.png"), f("c.pdf"))

    @Test fun tapping_a_chip_selects_it_and_narrows_results() {
        var filter by mutableStateOf(TypeFilter.ALL)
        rule.setContent {
            PatronHubTheme(mode = ThemeMode.LIGHT, dynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    listOf(TypeFilter.ALL to "All", TypeFilter.IMAGES to "Images").forEach { (t, l) ->
                        FilterChip(selected = filter == t, onClick = { filter = t }, label = { Text(l) })
                    }
                    SearchRefiner.apply(items, filter, SearchSort.NAME).forEach { Text(it.name) }
                }
            }
        }
        rule.onNodeWithText("c.pdf").assertExists()
        rule.onNodeWithText("Images").performClick()
        rule.onNodeWithText("Images").assertIsSelected().assertIsEnabled()
        rule.onNodeWithText("c.pdf").assertDoesNotExist()
        rule.onNodeWithText("a.jpg").assertExists()
        assertEquals(TypeFilter.IMAGES, filter)
    }

    @Test fun accents_exist_for_file_types_in_both_themes_and_not_for_folders() {
        for (dark in listOf(false, true)) {
            for (r in listOf(AccentRole.IMAGE, AccentRole.VIDEO, AccentRole.AUDIO, AccentRole.DOCUMENT, AccentRole.ARCHIVE, AccentRole.APK)) assertNotNull(typeAccent(r, dark))
            assertNull(typeAccent(AccentRole.FOLDER, dark))
        }
    }
}
