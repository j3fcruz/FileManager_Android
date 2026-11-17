package com.patronhubdevs.filemanager.feature.archive

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.designsystem.ErrorState
import com.patronhubdevs.filemanager.core.designsystem.LoadingState
import com.patronhubdevs.filemanager.core.common.NavArg
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.IoDispatcher
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipEngine
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipEntryInfo
import com.patronhubdevs.filemanager.core.filesystem.ops.OperationCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ArchiveUiState(
    val loading: Boolean = true,
    val entries: List<ZipEntryInfo> = emptyList(),
    val selected: Set<String> = emptySet(),
    val error: String? = null,
    val message: String? = null,
)

@HiltViewModel
class ArchiveViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val zip: ZipEngine,
    private val coordinator: OperationCoordinator,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    val archive = FileRef(NavArg.decode(checkNotNull(saved.get<String>("ref"))))
    /** Extraction target = the directory chosen by the caller (the folder containing the archive). */
    private val destDir = FileRef(NavArg.decode(saved.get<String>("dest").orEmpty()))
    private val _state = MutableStateFlow(ArchiveUiState())
    val state: StateFlow<ArchiveUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            when (val r = withContext(io) { zip.list(archive) }) {
                is AppResult.Success -> _state.update { it.copy(loading = false, entries = r.value) }
                is AppResult.Failure -> _state.update { it.copy(loading = false, error = r.error.message) }
            }
        }
    }

    fun toggle(name: String) = _state.update { it.copy(selected = if (name in it.selected) it.selected - name else it.selected + name) }

    fun extract(selectedOnly: Boolean) {
        val only = if (selectedOnly) _state.value.selected.ifEmpty { return } else null
        val ok = coordinator.unzip(archive, destDir, only)
        _state.update { it.copy(message = if (ok) "Extraction started (see progress in the folder view)" else "Another operation is running") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(onBack: () -> Unit, viewModel: ArchiveViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(topBar = {
        AppTopBar(title = "Archive contents", onBack = onBack)
    }) { pad ->
        Column(Modifier.padding(pad)) {
            when {
                s.loading -> LoadingState()
                s.error != null -> ErrorState(s.error!!)
                else -> {
                    Row(Modifier.padding(12.dp)) {
                        Button(onClick = { viewModel.extract(false) }) { Text("Extract all") }
                        Button(onClick = { viewModel.extract(true) }, enabled = s.selected.isNotEmpty(), modifier = Modifier.padding(start = 8.dp)) { Text("Extract ${s.selected.size} selected") }
                    }
                    s.message?.let { Text(it, Modifier.padding(horizontal = 16.dp)) }
                    Text("Files are never extracted outside the destination folder; existing files are kept (new files get a numbered name).", Modifier.padding(16.dp), style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                    LazyColumn {
                        items(s.entries, key = { it.name }) { e ->
                            ListItem(
                                modifier = Modifier.clickable(enabled = !e.isDirectory) { viewModel.toggle(e.name) },
                                headlineContent = { Text(e.name, maxLines = 1) },
                                supportingContent = { Text(if (e.isDirectory) "Folder" else if (e.size >= 0) Formatters.size(e.size) else "Size unknown") },
                                leadingContent = { if (!e.isDirectory) Checkbox(e.name in s.selected, null) },
                            )
                        }
                    }
                }
            }
        }
    }
}
