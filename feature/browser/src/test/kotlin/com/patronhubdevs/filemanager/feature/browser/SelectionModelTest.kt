package com.patronhubdevs.filemanager.feature.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-logic regression tests for the single selection source of truth. Run by tools/jvm-harness. */
class SelectionModelTest {
    private val none = SelectionState()

    @Test fun `long-press selects that item and enters selection mode`() {
        val s = none.select("/a/b.txt")
        assertTrue(s.isActive); assertEquals(setOf("/a/b.txt"), s.ids); assertEquals(1, s.count)
        assertFalse(s.isSelected("/a/c.txt"))
    }

    @Test fun `checkbox selects then deselects`() {
        val on = none.setChecked("a", true)
        assertTrue(on.isSelected("a"))
        val off = on.setChecked("a", false)
        assertFalse(off.isSelected("a")); assertFalse("mode ends when the last item is unticked", off.isActive)
    }

    @Test fun `multiple items including folders can be selected and count is exact`() {
        val s = none.select("dir/").select("file.txt").setChecked("other.bin", true)
        assertEquals(3, s.count); assertEquals(setOf("dir/", "file.txt", "other.bin"), s.ids)
    }

    @Test fun `tap while selecting toggles and last deselect exits mode`() {
        val s1 = none.select("a").toggle("b")
        assertEquals(setOf("a", "b"), s1.ids)
        val s2 = s1.toggle("a").toggle("b")
        assertEquals(0, s2.count); assertFalse(s2.isActive)
    }

    @Test fun `tap actions - open outside selection, toggle inside selection`() {
        assertEquals(TapAction.OpenFile, tapAction(selectionActive = false, isDirectory = false, isZip = false))
        assertEquals(TapAction.OpenFolder, tapAction(false, isDirectory = true, isZip = false))
        assertEquals(TapAction.OpenArchive, tapAction(false, false, isZip = true))
        listOf(true to false, false to false, false to true).forEach { (dir, zip) ->
            assertEquals(TapAction.ToggleSelection, tapAction(true, dir, zip))
        }
    }

    @Test fun `selection is keyed by stable id so reordering or view switch cannot change it`() {
        val s = none.select("c").select("a")
        val reordered = listOf("z", "c", "b", "a")   // different sort order / grid vs list
        assertEquals(s, s.retainOnly(reordered.toSet()))
        assertSame("nothing removed -> same instance", s, s.retainOnly(reordered.toSet()))
    }

    @Test fun `state is immutable`() {
        val s = none.select("a")
        s.select("b"); s.toggle("a"); s.clear()
        assertEquals(setOf("a"), s.ids)
    }

    @Test fun `clear exits selection mode`() {
        val s = none.select("a").select("b").clear()
        assertFalse(s.isActive); assertEquals(0, s.count)
    }

    @Test fun `failed or cancelled operation preserves selection, success clears`() {
        val s = none.select("a").select("b")
        assertSame(s, s.afterOperation(completeSuccess = false))
        assertTrue(s.afterOperation(false).isActive)
        assertFalse(s.afterOperation(completeSuccess = true).isActive)
    }

    @Test fun `duplicate events never produce a wrong state`() {
        val once = none.select("a")
        assertEquals(once, once.select("a"))                                  // long-press twice
        assertEquals(once, once.setChecked("a", true))                        // long-press then checkbox event
        assertEquals(none, none.setChecked("a", false))                       // unticking an unselected item
        assertEquals(none, once.setChecked("a", false).setChecked("a", false))
        assertEquals(once, none.setChecked("a", true).setChecked("a", true))
    }

    @Test fun `armed mode via menu is active with nothing selected and ends on first change`() {
        val armed = none.arm()
        assertTrue(armed.isActive); assertEquals(0, armed.count)
        val one = armed.select("a")
        assertTrue(one.isActive); assertFalse(one.armed)
        assertFalse(one.toggle("a").isActive)
    }

    @Test fun `ids of vanished items are pruned and mode ends if none remain`() {
        val s = none.select("a").select("gone")
        val pruned = s.retainOnly(setOf("a", "b"))
        assertEquals(setOf("a"), pruned.ids)
        assertFalse(s.select("x").retainOnly(emptySet()).isActive)
        assertTrue("armed mode survives a reload", none.arm().retainOnly(setOf("a")).isActive)
    }

    @Test fun `select all replaces selection and empty list is inactive`() {
        assertEquals(setOf("a", "b", "c"), none.select("a").selectAll(listOf("a", "b", "c")).ids)
        assertFalse(none.select("a").selectAll(emptyList()).isActive)
    }
}
