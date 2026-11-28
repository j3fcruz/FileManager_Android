package com.patronhubdevs.filemanager.feature.browser

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.database.FileMetaRepository
import com.patronhubdevs.filemanager.core.filesystem.DirectoryRepository
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.filesystem.FileListProcessor
import com.patronhubdevs.filemanager.core.common.NavArg
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.IoDispatcher
import com.patronhubdevs.filemanager.core.filesystem.ListOptions
import com.patronhubdevs.filemanager.core.filesystem.ListingEvent
import com.patronhubdevs.filemanager.core.filesystem.SortField
import com.patronhubdevs.filemanager.core.filesystem.SortOrder
import com.patronhubdevs.filemanager.core.filesystem.SortSpec
import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionPrompt
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import com.patronhubdevs.filemanager.core.filesystem.ops.OperationCoordinator
import com.patronhubdevs.filemanager.core.filesystem.ops.RunningOperation
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Single explicit screen state; derived so the booleans below can never produce a contradictory UI. */
sealed interface ListingState {
    data object Loading : ListingState
    data object Content : ListingState
    data class Empty(val filtered: Boolean, val appSandbox: Boolean) : ListingState
    data class Error(val message: String) : ListingState
}

data class Crumb(val label: String, val ref: FileRef)

enum class ClipboardMode { COPY, MOVE }
data class Clipboard(val items: List<FileItem>, val mode: ClipboardMode)

data class BrowserUiState(
    val current: FileRef? = null,
    val title: String = "",
    val breadcrumbs: List<Crumb> = emptyList(),
    val items: List<FileItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val selection: SelectionState = SelectionState(),
    val options: ListOptions = ListOptions(),
    val grid: Boolean = false,
    val clipboard: Clipboard? = null,
    val message: String? = null,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val favorites: Set<String> = emptySet(),
    val running: RunningOperation? = null,
    val prompt: CollisionPrompt? = null,
    val confirmDelete: Boolean = true,
    /** True when browsing the app-private folder (Android/data/<pkg>), which is empty by design. */
    val isAppSandbox: Boolean = false,
) {
    /** MediaStore category views (Images/Videos/...): read-only listings, deletion needs a system prompt. */
    val isMediaView: Boolean get() = current?.isMedia == true
    val listing: ListingState
        get() = when {
            error != null -> ListingState.Error(error)
            isLoading && items.isEmpty() -> ListingState.Loading
            items.isEmpty() -> ListingState.Empty(options.nameQuery.isNotBlank(), isAppSandbox)
            else -> ListingState.Content
        }
    val selectionMode: Boolean get() = selection.isActive
}

@HiltViewModel
class BrowserViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val directories: DirectoryRepository,
    private val ops: FileOperations,
    private val coordinator: OperationCoordinator,
    private val meta: FileMetaRepository,
    private val settings: SettingsRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    /** Root of this browsing session (also the top breadcrumb). */
    private val rootRef = FileRef(NavArg.decode(checkNotNull(savedState.get<String>("ref"))))
    private val rootLabel: String = NavArg.decode(savedState.get<String>("label") ?: "Storage")

    // Raw listing kept separate from filter/sort so changing options doesn't re-read the disk.
    private val raw = MutableStateFlow<List<FileItem>>(emptyList())
    private val local = MutableStateFlow(
        BrowserUiState(
            current = rootRef, title = rootLabel, breadcrumbs = listOf(Crumb(rootLabel, rootRef)),
            isAppSandbox = !rootRef.isSaf && !rootRef.isMedia && rootRef.value.contains("/Android/data/"),
        ),
    )

    // Navigation history (back/forward) of FileRef + breadcrumb trails.
    private val backStack = ArrayDeque<Pair<FileRef, List<Crumb>>>()
    private val forwardStack = ArrayDeque<Pair<FileRef, List<Crumb>>>()
    private var listJob: Job? = null

    val state: StateFlow<BrowserUiState> = buildState()

    private fun buildState(): StateFlow<BrowserUiState> {
        val a = combine(local, raw, settings.settings) { l, r, s ->
            val sort = SortSpec(
                field = runCatching { SortField.valueOf(s.sortField) }.getOrDefault(SortField.NAME),
                order = if (s.sortDescending) SortOrder.DESCENDING else SortOrder.ASCENDING,
            )
            val opts = l.options.copy(showHidden = s.showHidden, sort = sort)
            Triple(l.copy(options = opts, grid = s.gridLayout, confirmDelete = s.confirmDelete), r, opts)
        }
        return combine(a, meta.observeFavorites(), coordinator.running, coordinator.prompt) { (l, r, opts), favs, running, prompt ->
            l.copy(
                items = FileListProcessor.process(r, opts),
                favorites = favs.map { it.uri }.toSet(),
                running = running,
                prompt = prompt,
                canGoBack = backStack.isNotEmpty(),
                canGoForward = forwardStack.isNotEmpty(),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)
    }

    init {
        load(rootRef)
        // Surface finished operation results as messages, then refresh listing.
        viewModelScope.launch {
            coordinator.lastResult.collect { r ->
                if (r != null) {
                    // Selection is cleared only when the whole operation succeeded; a failed or cancelled
                    // operation keeps it so the user can retry. refresh() preserves it (pruned to what still exists).
                    local.update {
                        it.copy(
                            message = r.summary(),
                            selection = it.selection.afterOperation(r.report.isCompleteSuccess),
                            clipboard = if (r.type.name == "MOVE" && r.report.failures.isEmpty()) null else it.clipboard,
                        )
                    }
                    coordinator.consumeResult()
                    refresh()
                }
            }
        }
    }

    // ------------------------------------------------------------ loading

    private fun load(ref: FileRef, keepSelection: Boolean = false) {
        listJob?.cancel()
        raw.value = emptyList()
        local.update { it.copy(current = ref, isAppSandbox = ref.isLocal && ref.value.contains("/Android/data/"), isLoading = true, error = null, selection = if (keepSelection) it.selection else SelectionState()) }
        val acc = ArrayList<FileItem>()
        listJob = viewModelScope.launch {
            directories.list(ref)
                // Last line of defence: an unexpected exception must become an Error state, never a
                // crashed scope or a silently stale "empty" screen.
                .catch { e -> if (e is kotlinx.coroutines.CancellationException) throw e; emit(ListingEvent.Failed(com.patronhubdevs.filemanager.core.common.FileError.Io(e.message ?: "Could not read folder"))) }
                .collect { ev ->
                when (ev) {
                    is ListingEvent.Batch -> { acc += ev.items; raw.value = acc.toList() }
                    is ListingEvent.Complete -> local.update { it.copy(isLoading = false, selection = it.selection.retainOnly(acc.mapTo(HashSet()) { i -> i.ref.value })) }
                    is ListingEvent.Failed -> local.update { it.copy(isLoading = false, error = ev.error.message) }
                }
            }
        }
    }

    fun refresh() = local.value.current?.let { load(it, keepSelection = true) }

    // ------------------------------------------------------------ navigation

    fun open(item: FileItem): Boolean {
        if (!item.isDirectory) return false
        val cur = local.value
        backStack.addLast((cur.current ?: rootRef) to cur.breadcrumbs)
        forwardStack.clear()
        val crumbs = cur.breadcrumbs + Crumb(item.name, item.ref)
        local.update { it.copy(breadcrumbs = crumbs, title = item.name) }
        load(item.ref)
        return true
    }

    fun goToCrumb(index: Int) {
        val cur = local.value
        if (index !in cur.breadcrumbs.indices || index == cur.breadcrumbs.lastIndex) return
        backStack.addLast((cur.current ?: rootRef) to cur.breadcrumbs)
        forwardStack.clear()
        val trail = cur.breadcrumbs.take(index + 1)
        local.update { it.copy(breadcrumbs = trail, title = trail.last().label) }
        load(trail.last().ref)
    }

    /** Back button: clear selection first, then history, then report "at root" to leave screen. */
    fun back(): Boolean {
        if (local.value.selectionMode) { clearSelection(); return true }
        val prev = backStack.removeLastOrNull() ?: return false
        val cur = local.value
        forwardStack.addLast((cur.current ?: rootRef) to cur.breadcrumbs)
        local.update { it.copy(breadcrumbs = prev.second, title = prev.second.last().label) }
        load(prev.first)
        return true
    }

    fun forward() {
        val next = forwardStack.removeLastOrNull() ?: return
        val cur = local.value
        backStack.addLast((cur.current ?: rootRef) to cur.breadcrumbs)
        local.update { it.copy(breadcrumbs = next.second, title = next.second.last().label) }
        load(next.first)
    }

    // ------------------------------------------------------------ options

    fun setQuery(q: String) = local.update { it.copy(options = it.options.copy(nameQuery = q)) }
    fun setExtensions(ext: Set<String>) = local.update { it.copy(options = it.options.copy(extensions = ext)) }

    fun setSort(field: SortField) = viewModelScope.launch {
        settings.update { s ->
            if (s.sortField == field.name) s.copy(sortDescending = !s.sortDescending) else s.copy(sortField = field.name, sortDescending = false)
        }
    }
    fun toggleHidden() = viewModelScope.launch { settings.update { it.copy(showHidden = !it.showHidden) } }
    fun toggleGrid() = viewModelScope.launch { settings.update { it.copy(gridLayout = !it.gridLayout) } }

    // ------------------------------------------------------------ selection

    /** Row tap while selecting. */
    fun toggleSelect(item: FileItem) = local.update { it.copy(selection = it.selection.toggle(item.ref.value)) }

    /** Long-press: select this item and enter selection mode (idempotent). */
    fun selectItem(item: FileItem) = local.update { it.copy(selection = it.selection.select(item.ref.value)) }

    /** Checkbox: explicit state, independent of the row's tap/long-press handlers. */
    fun setChecked(item: FileItem, checked: Boolean) = local.update { it.copy(selection = it.selection.setChecked(item.ref.value, checked)) }

    fun startSelection() = local.update { it.copy(selection = it.selection.arm()) }
    fun selectAll() = local.update { it.copy(selection = it.selection.selectAll(state.value.items.map { i -> i.ref.value })) }
    fun clearSelection() = local.update { it.copy(selection = SelectionState()) }

    /**
     * MediaStore items are not deletable through DocumentsContract. API 30+ provides a system
     * confirmation (createDeleteRequest); the screen launches the returned IntentSender.
     * Returns null where unsupported (API < 30) - caller shows an explanation.
     */
    fun mediaDeleteRequest(): android.content.IntentSender? {
        val uris = selected().map { Uri.parse(it.ref.value) }
        if (uris.isEmpty() || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return null
        return runCatching { android.provider.MediaStore.createDeleteRequest(appContext.contentResolver, uris).intentSender }.getOrNull()
    }

    fun onMediaDeleteResult(confirmed: Boolean) {
        val n = local.value.selection.count
        // Cancelled system prompt = nothing happened: keep the selection.
        local.update { it.copy(selection = it.selection.afterOperation(confirmed), message = if (confirmed) "Deleted $n item(s)" else "Delete cancelled - nothing was deleted") }
        if (confirmed) refresh()
    }

    private fun selected(): List<FileItem> {
        val sel = local.value.selection
        return raw.value.filter { sel.isSelected(it.ref.value) }
    }

    // ------------------------------------------------------------ operations

    fun copySelection() { val s = selected(); if (s.isNotEmpty()) local.update { it.copy(clipboard = Clipboard(s, ClipboardMode.COPY), selection = SelectionState(), message = "${s.size} copied") } }
    fun cutSelection() { val s = selected(); if (s.isNotEmpty()) local.update { it.copy(clipboard = Clipboard(s, ClipboardMode.MOVE), selection = SelectionState(), message = "${s.size} ready to move") } }
    fun clearClipboard() = local.update { it.copy(clipboard = null) }

    fun paste() {
        val cb = local.value.clipboard ?: return
        val dest = local.value.current ?: return
        val started = if (cb.mode == ClipboardMode.COPY) coordinator.copy(cb.items, dest) else coordinator.move(cb.items, dest)
        if (!started) message("Another operation is still running")
    }

    fun trashSelection() { val s = selected(); if (s.isNotEmpty() && !coordinator.moveToTrash(s)) message("Another operation is still running") }
    fun deleteSelectionPermanently() { val s = selected(); if (s.isNotEmpty() && !coordinator.deletePermanently(s)) message("Another operation is still running") }
    fun zipSelection(name: String) {
        val s = selected(); val dest = local.value.current ?: return
        if (s.isNotEmpty() && !coordinator.zipItems(s, dest, name.ifBlank { "archive" }.let { if (it.endsWith(".zip", true)) it else "$it.zip" })) message("Another operation is still running")
    }
    fun extractHere(item: FileItem) {
        val dest = local.value.current ?: return
        if (!coordinator.unzip(item.ref, dest)) message("Another operation is still running")
    }
    fun cancelOperation() = coordinator.cancel()

    fun createFolder(name: String) = viewModelScope.launch {
        val cur = local.value.current ?: return@launch
        report(withContext(io) { ops.createFolder(cur, name.trim()) }, "Folder created")
    }

    fun createFile(name: String) = viewModelScope.launch {
        val cur = local.value.current ?: return@launch
        val n = name.trim()
        report(withContext(io) { ops.createFile(cur, n, com.patronhubdevs.filemanager.core.filesystem.MimeCategories.mimeFor(n.substringAfterLast('.', ""))) }, "File created")
    }

    fun rename(item: FileItem, newName: String) = viewModelScope.launch {
        when (val r = withContext(io) { ops.rename(item, newName.trim()) }) {
            is AppResult.Success -> { meta.onRenamed(item.ref.value, r.value.value, newName.trim()); message("Renamed"); clearSelection(); refresh() }
            is AppResult.Failure -> message(r.error.message)
        }
    }

    fun toggleFavorite(item: FileItem) = viewModelScope.launch {
        val isFav = item.ref.value in state.value.favorites
        meta.toggleFavorite(item.ref.value, item.name, item.isDirectory, isFav)
    }

    fun addBookmarkHere() = viewModelScope.launch {
        val s = local.value
        s.current?.let { meta.addBookmark(it.value, s.title); message("Bookmarked") }
    }

    fun markOpened(item: FileItem) = viewModelScope.launch { meta.markOpened(item.ref.value, item.name, item.mimeType) }

    private fun <T> report(r: AppResult<T>, ok: String) = when (r) {
        is AppResult.Success -> { message(ok); refresh() }
        is AppResult.Failure -> message(r.error.message)
    }

    private fun message(m: String) = local.update { it.copy(message = m) }
    fun showMessage(m: String) = message(m)
    fun messageShown() = local.update { it.copy(message = null) }
}
