package com.patronhubdevs.filemanager.feature.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import com.patronhubdevs.filemanager.core.designsystem.BreadcrumbBar
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.FileGridItem
import com.patronhubdevs.filemanager.core.designsystem.FileListItem
import com.patronhubdevs.filemanager.core.designsystem.FileOperationDialog
import com.patronhubdevs.filemanager.core.designsystem.OperationProgressBar
import com.patronhubdevs.filemanager.core.designsystem.Spacing
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.designsystem.ConfirmDialog
import com.patronhubdevs.filemanager.core.designsystem.EmptyState
import com.patronhubdevs.filemanager.core.designsystem.ErrorState
import com.patronhubdevs.filemanager.core.designsystem.LoadingState
import com.patronhubdevs.filemanager.core.filesystem.FileCategory
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.filesystem.MimeCategories
import com.patronhubdevs.filemanager.core.filesystem.SortField
import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionPolicy

fun categoryIcon(item: FileItem): ImageVector = when (MimeCategories.categoryOf(item)) {
    FileCategory.FOLDER -> Icons.Outlined.Folder
    FileCategory.IMAGE -> Icons.Outlined.Image
    FileCategory.VIDEO -> Icons.Outlined.VideoFile
    FileCategory.AUDIO -> Icons.Outlined.AudioFile
    FileCategory.DOCUMENT -> Icons.Outlined.Description
    FileCategory.ARCHIVE -> Icons.Outlined.Archive
    FileCategory.APK -> Icons.Outlined.Android
    FileCategory.CODE, FileCategory.TEXT -> Icons.Outlined.Code
    FileCategory.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

private sealed interface Dialog {
    data object NewFolder : Dialog
    data object NewFile : Dialog
    data class Rename(val item: FileItem) : Dialog
    data object ConfirmTrash : Dialog
    data object ConfirmDeleteForever : Dialog
    data object ZipName : Dialog
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BrowserScreen(
    onExit: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onOpenArchive: (archive: FileItem, destDir: com.patronhubdevs.filemanager.core.filesystem.FileRef) -> Unit,
    onSearch: (com.patronhubdevs.filemanager.core.filesystem.FileRef) -> Unit = {},
    viewModel: BrowserViewModel = hiltViewModel(),
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }

    val mediaDelete = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
    ) { r -> viewModel.onMediaDeleteResult(r.resultCode == android.app.Activity.RESULT_OK) }
    fun deleteSelected() {
        if (s.isMediaView) {
            val sender = viewModel.mediaDeleteRequest()
            if (sender != null) mediaDelete.launch(androidx.activity.result.IntentSenderRequest.Builder(sender).build())
            else viewModel.showMessage("Deleting from category views needs Android 11+. Open the folder via storage access instead.")
        } else viewModel.deleteSelectionPermanently()
    }

    BackHandler { if (!viewModel.back()) onExit() }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.messageShown() } }

    fun onTap(item: FileItem) {
        val isZip = MimeCategories.categoryOf(item) == FileCategory.ARCHIVE && item.extension == "zip"
        when (tapAction(s.selectionMode, item.isDirectory, isZip)) {
            TapAction.ToggleSelection -> viewModel.toggleSelect(item)
            TapAction.OpenFolder -> viewModel.open(item)
            TapAction.OpenArchive -> s.current?.let { onOpenArchive(item, it) }
            TapAction.OpenFile -> { viewModel.markOpened(item); onOpenFile(item) }
        }
    }

    Scaffold(
        topBar = {
            if (s.selectionMode) {
                TopAppBar(
                    title = { Text("${s.selection.count} selected") },
                    navigationIcon = { IconButton(onClick = viewModel::clearSelection) { Icon(Icons.Outlined.Close, "Clear selection") } },
                    actions = {
                        IconButton(onClick = viewModel::selectAll) { Icon(Icons.Outlined.SelectAll, "Select all") }
                        IconButton(onClick = viewModel::copySelection, enabled = (s.selection.count > 0)) { Icon(Icons.Outlined.ContentCopy, "Copy") }
                        if (!s.isMediaView) IconButton(onClick = viewModel::cutSelection, enabled = (s.selection.count > 0)) { Icon(Icons.Outlined.ContentCut, "Move") }
                        IconButton(
                            enabled = (s.selection.count > 0),
                            onClick = { dialog = if (s.isMediaView) Dialog.ConfirmDeleteForever else Dialog.ConfirmTrash },
                        ) { Icon(Icons.Outlined.Delete, if (s.isMediaView) "Delete" else "Move to trash") }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                            DropdownMenu(menuOpen, { menuOpen = false }) {
                                if (!s.isMediaView) {
                                    DropdownMenuItem(text = { Text("Create ZIP") }, enabled = (s.selection.count > 0), onClick = { menuOpen = false; dialog = Dialog.ZipName })
                                    DropdownMenuItem(text = { Text("Delete permanently") }, enabled = (s.selection.count > 0), onClick = { menuOpen = false; dialog = Dialog.ConfirmDeleteForever })
                                }
                                if (s.selection.count == 1 && !s.isMediaView) {
                                    val one = s.items.firstOrNull { s.selection.isSelected(it.ref.value) }
                                    if (one != null) {
                                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; dialog = Dialog.Rename(one) })
                                        DropdownMenuItem(
                                            text = { Text(if (one.ref.value in s.favorites) "Remove favorite" else "Add favorite") },
                                            onClick = { menuOpen = false; viewModel.toggleFavorite(one) },
                                        )
                                        if (one.extension == "zip") DropdownMenuItem(text = { Text("Extract here") }, onClick = { menuOpen = false; viewModel.extractHere(one) })
                                    }
                                }
                            }
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        if (searching) {
                            OutlinedTextField(
                                value = s.options.nameQuery, onValueChange = viewModel::setQuery, singleLine = true,
                                placeholder = { Text("Filter by name") }, modifier = Modifier.fillMaxWidth(),
                            )
                        } else Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                    },
                    navigationIcon = { IconButton(onClick = { if (!viewModel.back()) onExit() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                    actions = {
                        if (searching) {
                            IconButton(onClick = { searching = false; viewModel.setQuery("") }) { Icon(Icons.Outlined.Close, "Close filter") }
                        } else {
                            IconButton(onClick = { s.current?.let(onSearch) }) { Icon(Icons.Outlined.Search, "Search in this folder and subfolders") }
                            IconButton(onClick = viewModel::toggleGrid) {
                                Icon(if (s.grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView, if (s.grid) "List view" else "Grid view")
                            }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                            DropdownMenu(menuOpen, { menuOpen = false }) {
                                SortField.entries.forEach { f ->
                                    DropdownMenuItem(text = { Text("Sort by ${f.name.lowercase()}") }, onClick = { menuOpen = false; viewModel.setSort(f) })
                                }
                                DropdownMenuItem(text = { Text("Select items") }, onClick = { menuOpen = false; viewModel.startSelection() })
                                DropdownMenuItem(text = { Text("Filter by name") }, onClick = { menuOpen = false; searching = true })
                                DropdownMenuItem(text = { Text(if (s.options.showHidden) "Hide hidden files" else "Show hidden files") }, onClick = { menuOpen = false; viewModel.toggleHidden() })
                                DropdownMenuItem(text = { Text("Bookmark this folder") }, onClick = { menuOpen = false; viewModel.addBookmarkHere() })
                                DropdownMenuItem(text = { Text("Refresh") }, onClick = { menuOpen = false; viewModel.refresh() })
                            }
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (!s.selectionMode && s.error == null && !s.isMediaView) {
                Box {
                    var fab by remember { mutableStateOf(false) }
                    FloatingActionButton(onClick = { fab = true }) { Icon(Icons.Outlined.Add, "Create new") }
                    DropdownMenu(fab, { fab = false }) {
                        DropdownMenuItem(text = { Text("New folder") }, onClick = { fab = false; dialog = Dialog.NewFolder })
                        DropdownMenuItem(text = { Text("New text file") }, onClick = { fab = false; dialog = Dialog.NewFile })
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            BreadcrumbBar(s.breadcrumbs.map { it.label }, onClick = viewModel::goToCrumb)

            s.running?.let { run ->
                val p = run.progress
                OperationProgressBar(
                    title = run.title, currentName = p?.currentName,
                    fraction = if (p != null && p.bytesTotal > 0) p.bytesDone.toFloat() / p.bytesTotal else null,
                    onCancel = viewModel::cancelOperation,
                )
            }

            s.clipboard?.let { cb ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${cb.items.size} to ${if (cb.mode == ClipboardMode.COPY) "copy" else "move"} into ${s.breadcrumbs.lastOrNull()?.label ?: "this folder"}",
                        Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = viewModel::paste, enabled = s.running == null) {
                        Icon(Icons.Outlined.ContentPaste, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Paste here")
                    }
                    TextButton(onClick = viewModel::clearClipboard) { Text("Dismiss") }
                }
            }

            Box(Modifier.weight(1f)) {
                when (val listing = s.listing) {
                    is ListingState.Error -> ErrorState(listing.message, onRetry = viewModel::refresh)
                    ListingState.Loading -> LoadingState()
                    is ListingState.Empty -> EmptyState(
                        when {
                            listing.filtered -> "No matches"
                            listing.appSandbox -> "App-private folder"
                            else -> "This folder is empty"
                        },
                        when {
                            listing.filtered -> "Try a different name."
                            listing.appSandbox -> "This is not your storage. Go back and tap the volume to grant access to your real folders."
                            else -> "Use + to create a folder or file."
                        },
                    )
                    ListingState.Content -> if (s.grid) LazyVerticalGrid(GridCells.Adaptive(Dimens.gridMinCell), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.sm)) {
                        gridItems(s.items, key = { it.ref.value }) { item ->
                            FileGridItem(
                                title = item.name, isFolder = item.isDirectory, selected = s.selection.isSelected(item.ref.value),
                                onClick = { onTap(item) }, onLongClick = { viewModel.selectItem(item) }, onCheckedChange = { checked -> viewModel.setChecked(item, checked) },
                                thumbnail = { Thumbnail(item, Modifier.size(Dimens.gridThumb)) },
                            )
                        }
                    }
                    else LazyColumn(Modifier.fillMaxSize()) {
                        items(s.items, key = { it.ref.value }) { item ->
                            FileListItem(
                                title = item.name,
                                subtitle = rowSubtitle(item),
                                icon = categoryIcon(item), isFolder = item.isDirectory,
                                selected = s.selection.isSelected(item.ref.value), favorite = item.ref.value in s.favorites,
                                onClick = { onTap(item) }, onLongClick = { viewModel.selectItem(item) }, onCheckedChange = { checked -> viewModel.setChecked(item, checked) },
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------------- dialogs ----------------
    when (val d = dialog) {
        Dialog.NewFolder -> NameDialog("New folder", "", "Create", { dialog = null }) { viewModel.createFolder(it); dialog = null }
        Dialog.NewFile -> NameDialog("New file", "untitled.txt", "Create", { dialog = null }) { viewModel.createFile(it); dialog = null }
        is Dialog.Rename -> NameDialog("Rename", d.item.name, "Rename", { dialog = null }) { viewModel.rename(d.item, it); dialog = null }
        Dialog.ZipName -> NameDialog("ZIP file name", "archive.zip", "Create", { dialog = null }) { viewModel.zipSelection(it); dialog = null }
        Dialog.ConfirmTrash -> FileOperationDialog(
            title = "Move to trash?",
            itemCount = s.selection.count, source = s.breadcrumbs.lastOrNull()?.label,
            message = "Items can be restored from Trash. Items from external locations are copied into app storage first.",
            confirmLabel = "Move to trash", destructive = false,
            onConfirm = { viewModel.trashSelection(); dialog = null }, onDismiss = { dialog = null },
        )
        Dialog.ConfirmDeleteForever -> FileOperationDialog(
            title = "Delete permanently?",
            itemCount = s.selection.count, source = s.breadcrumbs.lastOrNull()?.label,
            message = "This cannot be undone." + if (s.isMediaView) " Android will ask you to confirm." else "",
            confirmLabel = "Delete permanently", destructive = true,
            onConfirm = { deleteSelected(); dialog = null }, onDismiss = { dialog = null },
        )
        null -> Unit
    }

    s.prompt?.let { p ->
        var all by remember(p) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { p.resolve(CollisionPolicy.SKIP, false) },
            title = { Text("Name conflict") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text("\"${p.collision.sourceName}\" already exists in ${s.breadcrumbs.lastOrNull()?.label ?: "the destination"}.")
                    Text("Replace overwrites it, Keep both adds a numbered copy, Skip leaves it untouched.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = Dimens.touchTarget).toggleable(all, role = Role.Checkbox, onValueChange = { all = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { Checkbox(all, null); Text("  Apply to all remaining conflicts") }
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { p.resolve(CollisionPolicy.OVERWRITE, all) }) { Text("Replace", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { p.resolve(CollisionPolicy.RENAME, all) }) { Text("Keep both") }
                }
            },
            dismissButton = { TextButton(onClick = { p.resolve(CollisionPolicy.SKIP, all) }) { Text("Skip") } },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank() && '/' !in text) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


private fun rowSubtitle(item: FileItem): String {
    val type = if (item.isDirectory) "Folder" else (item.extension.takeIf { it.isNotBlank() }?.uppercase() ?: "File")
    val size = if (item.isDirectory) null else Formatters.size(item.sizeBytes)
    return listOfNotNull(type, size, Formatters.date(item.lastModified)).joinToString(" · ")
}
