package com.patronhubdevs.filemanager.feature.browser

/**
 * Single source of truth for file selection. Pure Kotlin (no Android types) so every rule is
 * unit-testable on the JVM. Items are identified by their stable id (FileRef value), never by
 * list position or object identity, so selection is independent of sorting, scrolling and the
 * list/grid switch.
 *
 * Every transition is idempotent where a duplicated UI event is possible (long-press and
 * checkbox use [select]/[setChecked]); only [toggle] (a row tap in selection mode) flips state.
 */
data class SelectionState(
    val ids: Set<String> = emptySet(),
    /** "Select items" menu entry: mode is on although nothing is ticked yet. Cleared by the first change. */
    val armed: Boolean = false,
) {
    val count: Int get() = ids.size
    val isActive: Boolean get() = armed || ids.isNotEmpty()
    fun isSelected(id: String): Boolean = id in ids

    /** Enter selection mode without selecting anything (menu entry). */
    fun arm(): SelectionState = copy(armed = true)

    /** Long-press: the item becomes selected and mode starts. Idempotent. */
    fun select(id: String): SelectionState = SelectionState(ids + id)

    fun deselect(id: String): SelectionState = SelectionState(ids - id)

    /** Checkbox: state is set explicitly, so a repeated event cannot flip it back. */
    fun setChecked(id: String, checked: Boolean): SelectionState = if (checked) select(id) else deselect(id)

    /** Row tap while selecting. Deselecting the last item leaves selection mode. */
    fun toggle(id: String): SelectionState = if (id in ids) deselect(id) else select(id)

    fun selectAll(allIds: Collection<String>): SelectionState = SelectionState(allIds.toSet())

    fun clear(): SelectionState = SelectionState()

    /** Drop ids that no longer exist (deleted, renamed, moved away). Mode ends if nothing is left. */
    fun retainOnly(existing: Set<String>): SelectionState {
        val kept = ids.intersect(existing)
        return if (kept.size == ids.size) this else SelectionState(kept, armed)
    }

    /** Selection is kept when an operation fails or is cancelled, cleared only on complete success. */
    fun afterOperation(completeSuccess: Boolean): SelectionState = if (completeSuccess) clear() else this
}

/** What a plain tap on an item must do. Mirrors the browser's real behavior in one testable place. */
sealed interface TapAction {
    data object ToggleSelection : TapAction
    data object OpenFolder : TapAction
    data object OpenArchive : TapAction
    data object OpenFile : TapAction
}

fun tapAction(selectionActive: Boolean, isDirectory: Boolean, isZip: Boolean): TapAction = when {
    selectionActive -> TapAction.ToggleSelection
    isDirectory -> TapAction.OpenFolder
    isZip -> TapAction.OpenArchive
    else -> TapAction.OpenFile
}
