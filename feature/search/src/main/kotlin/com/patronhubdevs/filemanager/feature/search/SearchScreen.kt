package com.patronhubdevs.filemanager.feature.search

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.designsystem.EmptyState
import com.patronhubdevs.filemanager.core.filesystem.DirectoryRepository
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.common.NavArg
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(val query: String = "", val results: List<FileItem> = emptyList(), val searching: Boolean = false, val capped: Boolean = false)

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

    fun onQuery(q: String) {
        job?.cancel()
        _state.value = SearchUiState(query = q, searching = q.isNotBlank())
        if (q.isBlank()) return
        job = viewModelScope.launch {
            val hidden = settings.settings.first().showHidden
            val acc = ArrayList<FileItem>()
            kotlinx.coroutines.delay(250) // debounce typing
            directories.search(root, q, hidden)
                .onCompletion { _state.value = _state.value.copy(searching = false, capped = acc.size >= MAX) }
                .collect { acc += it; _state.value = _state.value.copy(results = acc.toList()) }
        }
    }

    private companion object { const val MAX = 2000 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(onBack: () -> Unit, onOpen: (FileItem) -> Unit, viewModel: SearchViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(topBar = {
        TopAppBar(
            title = { OutlinedTextField(s.query, viewModel::onQuery, singleLine = true, placeholder = { Text("Search file names") }, modifier = Modifier.fillMaxWidth()) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
        )
    }) { pad ->
        Column(Modifier.padding(pad)) {
            if (s.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (s.results.isEmpty() && !s.searching) EmptyState(if (s.query.isBlank()) "Search this location" else "No matches")
            else LazyColumn {
                items(s.results, key = { it.ref.value }) { f ->
                    ListItem(
                        modifier = Modifier.clickable { onOpen(f) },
                        headlineContent = { Text(f.name, maxLines = 1) },
                        supportingContent = { Text(if (f.isDirectory) "Folder" else Formatters.size(f.sizeBytes) + " · " + Formatters.date(f.lastModified)) },
                        leadingContent = { Icon(if (f.isDirectory) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile, null) },
                    )
                }
                if (s.capped) item { Text("Showing first 2000 matches. Refine your search.", Modifier.padding(16.dp)) }
            }
        }
    }
}
