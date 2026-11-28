package com.patronhubdevs.filemanager.feature.network

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.designsystem.ConfirmDialog
import com.patronhubdevs.filemanager.core.designsystem.EmptyState
import com.patronhubdevs.filemanager.core.designsystem.ErrorState
import com.patronhubdevs.filemanager.core.filesystem.FileRef

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(onBack: () -> Unit, viewModel: NetworkViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var addDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<RemoteEntry?>(null) }
    var downloadTarget by remember { mutableStateOf<RemoteEntry?>(null) }
    var mkdirDialog by remember { mutableStateOf(false) }

    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.messageShown() } }

    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.upload(uri) }
    val destPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val e = downloadTarget
        if (tree != null && e != null) {
            viewModel.download(e, FileRef.saf(DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)).toString()))
        }
        downloadTarget = null
    }

    val connected = s.connected
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(connected?.let { "${it.host}\\${it.share}\\${s.path}" } ?: "Network (SMB)", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = { if (connected == null) onBack() else if (s.path.isEmpty()) viewModel.disconnect() else viewModel.up() }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (connected != null) {
                        IconButton(onClick = { mkdirDialog = true }) { Icon(Icons.Outlined.CreateNewFolder, "New remote folder") }
                        IconButton(onClick = { viewModel.expectExternalUi(); uploadPicker.launch(arrayOf("*/*")) }) { Icon(Icons.Outlined.Upload, "Upload file") }
                    }
                },
            )
        },
        floatingActionButton = { if (connected == null) FloatingActionButton(onClick = { addDialog = true }) { Icon(Icons.Outlined.Add, "Add connection") } },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (s.transferred > 0 && s.busy) Text("Transferred ${Formatters.size(s.transferred)}", Modifier.padding(horizontal = 16.dp))
            when {
                s.error != null -> ErrorState(s.error!!, onRetry = if (connected != null) ({ viewModel.refresh(); Unit }) else null)
                connected == null -> if (s.profiles.isEmpty()) EmptyState("No connections", "Add an SMB server to browse files on your local network. Traffic uses SMB3 encryption when requested; servers without it are refused.")
                else LazyColumn {
                    items(s.profiles, key = { it.id }) { p ->
                        ListItem(
                            modifier = Modifier.clickable { viewModel.connect(p) },
                            headlineContent = { Text(p.label) },
                            supportingContent = { Text("${p.host}:${p.port}\\${p.share} · ${p.username}") },
                            trailingContent = { IconButton(onClick = { viewModel.deleteProfile(p) }) { Icon(Icons.Outlined.Delete, "Delete connection ${p.label}") } },
                        )
                    }
                }
                s.entries.isEmpty() && !s.busy -> EmptyState("Empty folder")
                else -> LazyColumn {
                    items(s.entries, key = { it.path }) { e ->
                        ListItem(
                            modifier = Modifier.clickable { viewModel.open(e) },
                            headlineContent = { Text(e.name, maxLines = 1) },
                            supportingContent = { Text(if (e.isDirectory) "Folder" else Formatters.size(e.size) + " · " + Formatters.date(e.modified)) },
                            leadingContent = { Icon(if (e.isDirectory) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile, null) },
                            trailingContent = {
                                androidx.compose.foundation.layout.Row {
                                    if (!e.isDirectory) IconButton(onClick = { downloadTarget = e; viewModel.expectExternalUi(); destPicker.launch(null) }) { Icon(Icons.Outlined.Download, "Download ${e.name}") }
                                    IconButton(onClick = { deleteTarget = e }) { Icon(Icons.Outlined.Delete, "Delete ${e.name}") }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (addDialog) AddConnectionDialog(onDismiss = { addDialog = false }) { l, h, p, sh, u, d, pw -> viewModel.saveProfile(l, h, p, sh, u, d, pw); addDialog = false }
    if (mkdirDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { mkdirDialog = false }, title = { Text("New remote folder") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(enabled = name.isNotBlank() && '\\' !in name && '/' !in name, onClick = { viewModel.mkdir(name); mkdirDialog = false }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { mkdirDialog = false }) { Text("Cancel") } },
        )
    }
    deleteTarget?.let { e ->
        ConfirmDialog("Delete on server?", "\"${e.name}\" will be permanently deleted from the remote share. This cannot be undone.", "Delete", destructive = true,
            onConfirm = { viewModel.delete(e); deleteTarget = null }, onDismiss = { deleteTarget = null })
    }
}

@Composable
private fun AddConnectionDialog(onDismiss: () -> Unit, onSave: (String, String, Int, String, String, String, CharArray) -> Unit) {
    var label by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("445") }
    var share by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    val portNum = port.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add SMB connection") },
        text = {
            Column {
                OutlinedTextField(label, { label = it }, label = { Text("Label (optional)") }, singleLine = true)
                OutlinedTextField(host, { host = it }, label = { Text("Server address") }, singleLine = true)
                OutlinedTextField(port, { port = it }, label = { Text("Port") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(share, { share = it }, label = { Text("Share name") }, singleLine = true)
                OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true)
                OutlinedTextField(domain, { domain = it }, label = { Text("Domain (optional)") }, singleLine = true)
                OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Text("The password is stored encrypted with an Android Keystore key.", Modifier.padding(top = 8.dp), style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
            }
        },
        confirmButton = {
            TextButton(enabled = host.isNotBlank() && share.isNotBlank() && portNum in 1..65535, onClick = { onSave(label, host, portNum!!, share, user, domain, pass.toCharArray()) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
