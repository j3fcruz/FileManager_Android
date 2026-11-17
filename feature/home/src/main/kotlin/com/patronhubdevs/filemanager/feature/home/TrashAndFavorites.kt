package com.patronhubdevs.filemanager.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.database.FavoriteEntity
import com.patronhubdevs.filemanager.core.database.FileMetaRepository
import com.patronhubdevs.filemanager.core.database.TrashDao
import com.patronhubdevs.filemanager.core.database.TrashEntity
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.designsystem.ConfirmDialog
import com.patronhubdevs.filemanager.core.designsystem.EmptyState
import com.patronhubdevs.filemanager.core.filesystem.TrashManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class TrashViewModel @Inject constructor(private val dao: TrashDao, private val manager: TrashManager) : ViewModel() {
    val items: StateFlow<List<TrashEntity>> = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val message = MutableStateFlow<String?>(null)

    fun restore(e: TrashEntity) = viewModelScope.launch {
        // Payload vanished or original folder gone => honest error instead of pretending.
        message.value = when (val r = manager.restore(e, fallbackDir = null) { false }) {
            is AppResult.Success -> "Restored ${e.originalName}"
            is AppResult.Failure -> r.error.message
        }
    }
    fun deleteForever(e: TrashEntity) = viewModelScope.launch { message.value = if (manager.deleteForever(e)) "Deleted" else "Could not delete" }
    fun empty() = viewModelScope.launch {
        val r = manager.empty()
        message.value = if (r.failures.isEmpty()) "Trash emptied" else "${r.failures.size} item(s) could not be deleted"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(onBack: () -> Unit, vm: TrashViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmEmpty by remember { mutableStateOf(false) }
    LaunchedEffect(msg) { msg?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    Scaffold(
        topBar = {
            AppTopBar(
                title = "Trash", subtitle = if (items.isEmpty()) null else "${items.size} item(s)", onBack = onBack,
                actions = { if (items.isNotEmpty()) IconButton(onClick = { confirmEmpty = true }) { Icon(Icons.Outlined.DeleteSweep, "Empty trash") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        if (items.isEmpty()) EmptyState("Trash is empty", "Deleted items stay here until you remove them.", modifier = Modifier.padding(pad))
        else LazyColumn(Modifier.padding(pad)) {
            items(items, key = { it.id }) { e ->
                ListItem(
                    headlineContent = { Text(e.originalName, maxLines = 1) },
                    supportingContent = { Text("${if (e.isDirectory) "Folder" else Formatters.size(e.sizeBytes)} · deleted ${Formatters.date(e.deletedAt)}") },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { vm.restore(e) }) { Icon(Icons.Outlined.Restore, "Restore ${e.originalName}") }
                            IconButton(onClick = { vm.deleteForever(e) }) { Icon(Icons.Outlined.DeleteForever, "Delete ${e.originalName} forever") }
                        }
                    },
                )
            }
        }
    }
    if (confirmEmpty) ConfirmDialog("Empty trash?", "All ${items.size} item(s) will be permanently deleted.", "Empty", destructive = true,
        onConfirm = { vm.empty(); confirmEmpty = false }, onDismiss = { confirmEmpty = false })
}

@HiltViewModel
class FavoritesViewModel @Inject constructor(private val meta: FileMetaRepository) : ViewModel() {
    val items: StateFlow<List<FavoriteEntity>> = meta.observeFavorites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun remove(uri: String) = viewModelScope.launch { meta.removeFavorite(uri) }

    /** Local favorites can be verified; SAF ones are assumed present until opening fails. */
    fun exists(f: FavoriteEntity): Boolean = f.uri.startsWith("content://") || File(f.uri).exists()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(onBack: (() -> Unit)?, onOpen: (FavoriteEntity) -> Unit, vm: FavoritesViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(title = "Favorites", onBack = onBack) }) { pad ->
        if (items.isEmpty()) EmptyState("No favorites", "Select an item and choose Add favorite.", Icons.Outlined.Star, Modifier.padding(pad))
        else LazyColumn(Modifier.padding(pad)) {
            items(items, key = { it.uri }) { f ->
                val missing = !vm.exists(f)
                ListItem(
                    modifier = Modifier.clickable(enabled = !missing) { onOpen(f) },
                    headlineContent = { Text(f.name, maxLines = 1) },
                    supportingContent = { Text(if (missing) "Missing — moved or deleted" else if (f.isDirectory) "Folder" else "File") },
                    trailingContent = { IconButton(onClick = { vm.remove(f.uri) }) { Icon(Icons.Outlined.DeleteForever, "Remove favorite ${f.name}") } },
                )
            }
        }
    }
}
