package com.patronhubdevs.filemanager.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.common.NavArg
import com.patronhubdevs.filemanager.core.designsystem.AccentRole
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.EmptyState
import com.patronhubdevs.filemanager.core.designsystem.IconSize
import com.patronhubdevs.filemanager.core.designsystem.Spacing
import com.patronhubdevs.filemanager.core.designsystem.typeAccent
import com.patronhubdevs.filemanager.core.filesystem.DirectoryRepository
import com.patronhubdevs.filemanager.core.filesystem.FileCategory
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.MimeCategories
import com.patronhubdevs.filemanager.core.filesystem.RecentSearches
import com.patronhubdevs.filemanager.core.filesystem.SearchRefiner
import com.patronhubdevs.filemanager.core.filesystem.SearchSort
import com.patronhubdevs.filemanager.core.filesystem.TypeFilter
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val results: List<FileItem> = emptyList(),
    val searching: Boolean = false,
    val capped: Boolean = false,
    val filter: TypeFilter = TypeFilter.ALL,
    val sort: SearchSort = SearchSort.RELEVANCE,
    val recents: List<String> = emptyList(),
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val directories: DirectoryRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val root = FileRef(NavArg.decode(checkNotNull(saved.get<String>("ref"))))
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            settings.recentSearchesRaw.collect { raw -> _state.value = _state.value.copy(recents = RecentSearches.decode(raw)) }
        }
    }

    fun onQuery(q: String) {
        job?.cancel()
        _state.value = _state.value.copy(query = q, results = emptyList(), searching = q.isNotBlank(), capped = false)
        if (q.isBlank()) return
        val mine = viewModelScope.launch {
            val hidden = settings.settings.first().showHidden
            val acc = ArrayList<FileItem>()
            kotlinx.coroutines.delay(250) // debounce typing
            directories.search(root, q, hidden)
                // A cancelled (superseded) search must not flip the new search's state.
                .onCompletion { cause -> if (cause == null) _state.value = _state.value.copy(searching = false, capped = acc.size >= MAX) }
                .collect { acc += it; _state.value = _state.value.copy(results = acc.toList()) }
        }
        job = mine
    }

    fun setFilter(f: TypeFilter) { _state.value = _state.value.copy(filter = f) }
    fun setSort(s: SearchSort) { _state.value = _state.value.copy(sort = s) }

    /** Called on keyboard "search" and when a result is opened, never per keystroke. */
    fun commitQuery() {
        val q = _state.value.query
        viewModelScope.launch { settings.setRecentSearchesRaw(RecentSearches.encode(RecentSearches.add(_state.value.recents, q))) }
    }

    fun clearRecents() { viewModelScope.launch { settings.setRecentSearchesRaw("") } }

    private companion object { const val MAX = 2000 }
}

private fun FileItem.role(): AccentRole = when (MimeCategories.categoryOf(this)) {
    FileCategory.IMAGE -> AccentRole.IMAGE
    FileCategory.VIDEO -> AccentRole.VIDEO
    FileCategory.AUDIO -> AccentRole.AUDIO
    FileCategory.DOCUMENT, FileCategory.TEXT, FileCategory.CODE -> AccentRole.DOCUMENT
    FileCategory.ARCHIVE -> AccentRole.ARCHIVE
    FileCategory.APK -> AccentRole.APK
    FileCategory.FOLDER -> AccentRole.FOLDER
    FileCategory.OTHER -> AccentRole.NEUTRAL
}

private fun FileItem.typeIcon(): ImageVector = when (MimeCategories.categoryOf(this)) {
    FileCategory.IMAGE -> Icons.Outlined.Image
    FileCategory.VIDEO -> Icons.Outlined.VideoFile
    FileCategory.AUDIO -> Icons.Outlined.AudioFile
    FileCategory.DOCUMENT, FileCategory.TEXT -> Icons.Outlined.Description
    FileCategory.CODE -> Icons.Outlined.Code
    FileCategory.ARCHIVE -> Icons.Outlined.Archive
    FileCategory.APK -> Icons.Outlined.Android
    FileCategory.FOLDER -> Icons.Outlined.Folder
    FileCategory.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

private fun FileItem.typeLabel(): String = when (MimeCategories.categoryOf(this)) {
    FileCategory.IMAGE -> "Image"
    FileCategory.VIDEO -> "Video"
    FileCategory.AUDIO -> "Audio"
    FileCategory.DOCUMENT -> "Document"
    FileCategory.TEXT -> "Text file"
    FileCategory.CODE -> "Source file"
    FileCategory.ARCHIVE -> "Archive"
    FileCategory.APK -> "APK"
    FileCategory.FOLDER -> "Folder"
    FileCategory.OTHER -> "File"
}

private fun TypeFilter.label(): String = when (this) {
    TypeFilter.ALL -> "All"
    TypeFilter.FOLDERS -> "Folders"
    TypeFilter.IMAGES -> "Images"
    TypeFilter.VIDEOS -> "Videos"
    TypeFilter.AUDIO -> "Audio"
    TypeFilter.DOCUMENTS -> "Documents"
    TypeFilter.ARCHIVES -> "Archives"
    TypeFilter.APKS -> "APKs"
}

private fun SearchSort.label(): String = when (this) {
    SearchSort.RELEVANCE -> "Found order"
    SearchSort.NAME -> "Name"
    SearchSort.NEWEST -> "Newest"
    SearchSort.LARGEST -> "Largest"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(onBack: () -> Unit, onOpen: (FileItem) -> Unit, viewModel: SearchViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val visible = remember(s.results, s.filter, s.sort) { SearchRefiner.apply(s.results, s.filter, s.sort) }
    val counts = remember(s.results) { SearchRefiner.counts(s.results) }

    Scaffold(topBar = {
        TopAppBar(
            title = {
                TextField(
                    value = s.query,
                    onValueChange = viewModel::onQuery,
                    singleLine = true,
                    placeholder = { Text("Search file names") },
                    trailingIcon = {
                        if (s.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onQuery(""); runCatching { focus.requestFocus() } }) {
                                Icon(Icons.Outlined.Close, "Clear search")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.commitQuery(); focusManager.clearFocus() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
        )
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxSize()) {
                if (s.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (s.query.isBlank()) {
                    RecentSearchList(s.recents, onPick = viewModel::onQuery, onClear = viewModel::clearRecents)
                } else {
                    FilterAndSortRow(s.filter, s.sort, counts, viewModel::setFilter, viewModel::setSort)
                    ResultCount(visible.size, s.results.size, s.filter, s.searching, s.capped)
                    if (visible.isEmpty() && !s.searching) {
                        NoResults(s.query, s.filter, s.results.isNotEmpty(), onShowAll = { viewModel.setFilter(TypeFilter.ALL) })
                    } else {
                        LazyColumn {
                            items(visible, key = { it.ref.value }) { f -> ResultRow(f) { viewModel.commitQuery(); onOpen(f) } }
                            if (s.capped) item { Text("Showing the first 2000 matches. Refine your search.", Modifier.padding(Spacing.lg), style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSearchList(recents: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    if (recents.isEmpty()) {
        EmptyState("Search this location", "Type part of a file or folder name.", Icons.Outlined.Search)
        return
    }
    Row(Modifier.fillMaxWidth().padding(start = Spacing.lg, end = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Text("Recent searches", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onClear) { Text("Clear") }
    }
    LazyColumn {
        items(recents, key = { it }) { q ->
            ListItem(
                modifier = Modifier.clickable { onPick(q) },
                headlineContent = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = { Icon(Icons.Outlined.History, null) },
                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            )
        }
    }
}

@Composable
private fun FilterAndSortRow(
    filter: TypeFilter, sort: SearchSort, counts: Map<TypeFilter, Int>,
    onFilter: (TypeFilter) -> Unit, onSort: (SearchSort) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            items(TypeFilter.entries.toList(), key = { it.name }) { f ->
                val n = counts[f] ?: 0
                FilterChip(
                    selected = f == filter,
                    onClick = { onFilter(f) },
                    enabled = n > 0 || f == filter || f == TypeFilter.ALL,
                    label = { Text(if (f == TypeFilter.ALL) f.label() else "${f.label()} $n") },
                    modifier = Modifier.semantics { contentDescription = "${f.label()}, $n results" + if (f == filter) ", selected" else "" },
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(Dimens.touchTarget)) {
                Icon(Icons.AutoMirrored.Outlined.Sort, "Sort results, currently ${sort.label()}")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                SearchSort.entries.forEach { o ->
                    DropdownMenuItem(
                        text = { Text(o.label() + if (o == sort) " ✓" else "") },
                        onClick = { onSort(o); menu = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultCount(shown: Int, total: Int, filter: TypeFilter, searching: Boolean, capped: Boolean) {
    val text = when {
        searching && total == 0 -> "Searching…"
        filter == TypeFilter.ALL -> "$shown result${if (shown == 1) "" else "s"}" + if (searching) " so far" else ""
        else -> "$shown of $total shown"
    }
    Text(
        text,
        Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun NoResults(query: String, filter: TypeFilter, hasOtherTypes: Boolean, onShowAll: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f, fill = false)) {
            EmptyState("No matches for “$query”", if (filter != TypeFilter.ALL && hasOtherTypes) "Nothing of type ${filter.label().lowercase()}, but other types matched." else "Check the spelling or search a parent folder.", Icons.Outlined.Search)
        }
        if (filter != TypeFilter.ALL && hasOtherTypes) TextButton(onClick = onShowAll) { Text("Show all types") }
    }
}

@Composable
private fun ResultRow(f: FileItem, onClick: () -> Unit) {
    val accent = typeAccent(f.role(), isSystemInDarkTheme())
    ListItem(
        modifier = Modifier.clickable(onClick = onClick).semantics(mergeDescendants = true) {
            contentDescription = "${f.typeLabel()} ${f.name}" + if (f.isDirectory) "" else ", ${Formatters.size(f.sizeBytes)}"
        },
        headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                if (f.isDirectory) "Folder · " + Formatters.date(f.lastModified) else f.typeLabel() + " · " + Formatters.size(f.sizeBytes) + " · " + Formatters.date(f.lastModified),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Box(
                Modifier.size(40.dp).background(accent?.container ?: MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(f.typeIcon(), null, Modifier.size(IconSize.md), tint = accent?.color ?: if (f.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
    )
}
