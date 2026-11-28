package com.patronhubdevs.filemanager.feature.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.designsystem.ConfirmDialog
import com.patronhubdevs.filemanager.core.designsystem.EmptyState
import com.patronhubdevs.filemanager.core.security.PrivateVault
import com.patronhubdevs.filemanager.core.security.VaultEntry
import com.patronhubdevs.filemanager.core.security.VaultIntegrityException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class VaultUi(val entries: List<VaultEntry> = emptyList(), val busy: Boolean = false, val message: String? = null)

@HiltViewModel
class VaultViewModel @Inject constructor(
    private val vault: PrivateVault,
    private val lock: com.patronhubdevs.filemanager.core.security.AppLockState,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _s = MutableStateFlow(VaultUi())
    val state: StateFlow<VaultUi> = _s.asStateFlow()

    /** Leaving for the system picker/save dialog must not trigger the app lock on return. */
    fun expectExternalUi() = lock.beginExternalFlow()

    init { reload() }

    private fun reload() = viewModelScope.launch {
        val list = withContext(Dispatchers.IO) { runCatching { vault.list() } }
        list.onSuccess { l -> _s.update { it.copy(entries = l) } }
            .onFailure { e -> _s.update { it.copy(message = "Vault unavailable: ${e.message}") } }
    }

    /** Encrypts a picked file into the vault. The ORIGINAL is left untouched and is not deleted. */
    fun add(uri: Uri) = viewModelScope.launch {
        _s.update { it.copy(busy = true) }
        val msg = withContext(Dispatchers.IO) {
            try {
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "file"
                context.contentResolver.openInputStream(uri)?.use { vault.add(name, it) } ?: error("Cannot read file")
                "Encrypted \"$name\". The original file was not removed; delete it yourself if you want only the encrypted copy."
            } catch (e: Exception) { "Failed: ${e.message}" }
        }
        _s.update { it.copy(busy = false, message = msg) }; reload()
    }

    /** Decrypts and writes to a user-chosen destination document. */
    fun export(entry: VaultEntry, dest: Uri) = viewModelScope.launch {
        val msg = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openOutputStream(dest, "wt")?.use { vault.extract(entry.id, it) } ?: error("Cannot write destination")
                "Exported \"${entry.originalName}\""
            } catch (e: VaultIntegrityException) { "Integrity check FAILED: file is corrupt or tampered with" }
            catch (e: Exception) { "Export failed: ${e.message}" }
        }
        _s.update { it.copy(message = msg) }
    }

    fun delete(entry: VaultEntry) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) { vault.delete(entry.id) }
        _s.update { it.copy(message = if (ok) "Deleted" else "Could not delete") }; reload()
    }

    fun messageShown() = _s.update { it.copy(message = null) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(onBack: () -> Unit, viewModel: VaultViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var exporting by remember { mutableStateOf<VaultEntry?>(null) }
    var deleting by remember { mutableStateOf<VaultEntry?>(null) }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.messageShown() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) viewModel.add(u) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { u ->
        val e = exporting; if (u != null && e != null) viewModel.export(e, u); exporting = null
    }

    Scaffold(
        topBar = { AppTopBar(title = "Private folder", onBack = onBack) },
        floatingActionButton = { FloatingActionButton(onClick = { viewModel.expectExternalUi(); picker.launch(arrayOf("*/*")) }) { Icon(Icons.Outlined.Add, "Add file to private folder") } },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            Text("Files here are encrypted with AES-256-GCM (authenticated) using a key protected by the Android Keystore, and stored in app-private storage. Uninstalling the app or clearing its data permanently destroys them.",
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            if (s.entries.isEmpty()) EmptyState("Nothing here yet", "Tap + to encrypt a file.")
            else LazyColumn(Modifier.fillMaxWidth()) {
                items(s.entries, key = { it.id }) { e ->
                    ListItem(
                        headlineContent = { Text(e.originalName, maxLines = 1) },
                        supportingContent = { Text(Formatters.size(e.encryptedSize) + " (encrypted)") },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { exporting = e; viewModel.expectExternalUi(); saver.launch(e.originalName) }) { Icon(Icons.Outlined.Download, "Export ${e.originalName}") }
                                IconButton(onClick = { deleting = e }) { Icon(Icons.Outlined.Delete, "Delete ${e.originalName}") }
                            }
                        },
                    )
                }
            }
        }
    }
    deleting?.let { e ->
        ConfirmDialog("Delete from private folder?", "\"${e.originalName}\" will be permanently destroyed.", "Delete", destructive = true,
            onConfirm = { viewModel.delete(e); deleting = null }, onDismiss = { deleting = null })
    }
}
