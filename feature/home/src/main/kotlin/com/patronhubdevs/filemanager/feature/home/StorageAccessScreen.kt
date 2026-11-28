package com.patronhubdevs.filemanager.feature.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.LoadingState
import com.patronhubdevs.filemanager.core.designsystem.SectionHeader
import com.patronhubdevs.filemanager.core.designsystem.SettingsDivider
import com.patronhubdevs.filemanager.core.designsystem.SettingsGroup
import com.patronhubdevs.filemanager.core.designsystem.SettingsItem
import com.patronhubdevs.filemanager.core.designsystem.Spacing
import com.patronhubdevs.filemanager.core.filesystem.StorageVolumeInfo
import com.patronhubdevs.filemanager.core.filesystem.VolumeKind
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.AllFilesAccess

/**
 * Starts the "grant All files access" flow: the system Settings screen on API 30+, a runtime permission
 * dialog on API 26-29. Only ever invoked by an explicit tap; nothing here prompts on its own.
 * [onReturn] runs when a runtime dialog finishes; the Settings route is re-checked by the ON_RESUME refresh.
 */
@Composable
internal fun rememberRequestAllFiles(allFiles: AllFilesAccess, onReturn: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onReturn() }
    return remember(allFiles, legacy) {
        {
            if (allFiles.needsSettingsScreen) context.startFirstResolvable(allFiles.settingsIntents())
            else legacy.launch(allFiles.legacyPermissions)
        }
    }
}

/** Starts the first intent the device can handle; the last one (app details) exists on every device. */
internal fun Context.startFirstResolvable(intents: List<Intent>) {
    for (i in intents) {
        try { startActivity(i); return } catch (_: ActivityNotFoundException) { /* try the next one */ } catch (_: SecurityException) { /* try the next one */ }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// One-time onboarding
// ---------------------------------------------------------------------------------------------------------------

/**
 * Shown once, the first time the app runs without full access. Either choice ends the prompt for good: it is
 * recorded as shown as soon as it is displayed, so back / "Not now" / process death never lead to a second prompt.
 * Full access can always be enabled later from Storage access.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllFilesOnboardingScreen(onDone: () -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.allFiles.markPromptShown() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    // If access was granted (Settings screen / dialog), the onboarding has done its job.
    LaunchedEffect(s.fullAccess) { if (s.fullAccess) onDone() }
    BackHandler(onBack = onDone)
    val request = rememberRequestAllFiles(viewModel.allFiles) { viewModel.refresh() }

    Scaffold { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxWidth().verticalScroll(rememberScrollState()).padding(Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                Icon(Icons.Outlined.FolderOpen, null, Modifier.padding(top = Spacing.xl), tint = MaterialTheme.colorScheme.primary)
                Text("See all your files", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Android normally lets an app open only the folders you pick one by one. Turning on All files access lets " +
                        "File Manager can browse, copy, move, rename and delete in your shared storage like a classic file manager.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                PointRow("What it does", "Opens your internal storage, and SD card or USB drive where Android exposes them, in one place.")
                PointRow("What it does not do", "It does not read or open other apps' private data, Android/data or Android/obb. Android blocks that and this app does not try to get around it.")
                PointRow("Your choice", "It is optional and you can turn it off any time in Android settings. Without it, folder access keeps working: you pick folders and Android remembers them.")
                PointRow("Privacy", "Files are never uploaded. The app only uses the network for SMB servers you add.")
                Button(onClick = request, Modifier.fillMaxWidth()) { Text("Enable full access") }
                OutlinedButton(onClick = onDone, Modifier.fillMaxWidth()) { Text("Not now, use folder access") }
                Text(
                    "You won't be asked again automatically. You can change this later under Storage access.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PointRow(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Storage access screen
// ---------------------------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAccessScreen(onBack: () -> Unit, actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val access = rememberStorageAccess(s, viewModel, actions)
    val request = rememberRequestAllFiles(viewModel.allFiles) { viewModel.refresh() }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    // The user may have toggled the permission in Settings; re-read it every time we come back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { AppTopBar(title = "Storage access", onBack = onBack) },
    ) { pad ->
        if (s.loadingVolumes) { LoadingState(Modifier.padding(pad)); return@Scaffold }
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxWidth().padding(horizontal = Spacing.lg).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    "Choose how this app reaches your files. Full access is optional; folder access always works.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.sm),
                )

                // ---- Full storage access
                SectionHeader("Full storage access")
                AccessCard(
                    title = "All files access",
                    status = if (s.fullAccess) "Enabled" else "Not enabled",
                    enabled = s.fullAccess,
                    description = if (s.fullAccess)
                        "You can browse shared storage directly. Copy, move, rename and delete work wherever Android permits."
                    else
                        "Lets the app browse your whole shared storage directly. Opens an Android settings screen where you switch it on.",
                ) {
                    if (s.fullAccess) {
                        OutlinedButton(onClick = request) { Text("Manage in Settings") }
                    } else {
                        Button(onClick = request) { Text("Enable") }
                    }
                }

                // ---- Folder access (SAF)
                SectionHeader("Folder access")
                SettingsGroup("") {
                    SettingsItem(
                        title = "Select folders", subtitle = "Pick a folder; Android remembers it until you remove it.",
                        icon = Icons.Outlined.CreateNewFolder, onClick = access.addFolder,
                    )
                    if (s.safRoots.isNotEmpty()) SettingsDivider()
                    s.safRoots.forEachIndexed { i, r ->
                        if (i > 0) SettingsDivider()
                        SettingsItem(
                            title = r.label, subtitle = "Tap to browse", icon = Icons.Outlined.FolderOpen, onClick = { access.openGrantedRoot(r) },
                            trailing = { IconButton(onClick = { viewModel.revokeTree(r) }) { Icon(Icons.Outlined.Delete, "Remove access to ${r.label}") } },
                        )
                    }
                }

                // ---- SD card & USB OTG
                val sd = s.volumes.filter { it.kind == VolumeKind.SD_CARD }
                val usb = s.volumes.filter { it.kind == VolumeKind.USB }
                SectionHeader("SD card")
                RemovableCard(Icons.Outlined.SdCard, "SD card", sd, s, access)
                SectionHeader("USB OTG")
                RemovableCard(Icons.Outlined.Usb, "USB drive", usb, s, access)

                // ---- Restrictions
                SectionHeader("What Android does not allow")
                Surface(
                    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(Dimens.borderWidth, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary)
                            Text("Some locations stay closed on purpose. This app does not try to bypass these limits.", style = MaterialTheme.typography.bodyMedium)
                        }
                        Bullet("Other apps' folders under Android/data and Android/obb are blocked on newer Android versions, even with All files access.")
                        Bullet("With folder access only, Android 11+ will not let you pick the root of internal storage, or the Download folder itself. Pick a subfolder such as DCIM, Documents or Music instead.")
                        Bullet("Some USB drives and vendor-specific volumes are not exposed by Android; if a drive does not appear, use \"Select folders\".")
                        Bullet("Protected system folders are never available to apps.")
                    }
                }

                OutlinedButton(
                    onClick = { context.startFirstResolvable(listOf(viewModel.allFiles.appDetailsIntent())) },
                    modifier = Modifier.padding(vertical = Spacing.sm),
                ) {
                    Icon(Icons.Outlined.Settings, null, Modifier.padding(end = Spacing.sm))
                    Text("Open Android app settings")
                }
            }
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text("•", style = MaterialTheme.typography.bodyMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AccessCard(
    title: String,
    status: String,
    enabled: Boolean,
    description: String,
    action: @Composable () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(Dimens.borderWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Icon(Icons.Outlined.VerifiedUser, null, tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                // Text label, not color alone, carries the state.
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.semantics { contentDescription = "$title: $status" },
                ) {
                    Text(status, Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs), style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            action()
        }
    }
}

@Composable
private fun RemovableCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    emptyTitle: String,
    volumes: List<StorageVolumeInfo>,
    s: HomeUiState,
    access: StorageAccess,
) {
    SettingsGroup("") {
        if (volumes.isEmpty()) {
            SettingsItem(
                title = "No $emptyTitle detected",
                subtitle = "Insert it and return here. If it is inserted but missing, use \"Select folders\" above.",
                icon = icon,
            )
        }
        volumes.forEachIndexed { i, v ->
            if (i > 0) SettingsDivider()
            val safGranted = s.volumeGrants.containsKey(v.safVolumeId)
            val status = when {
                !v.isMounted -> "Not mounted"
                s.fullAccess && v.fullRoot != null -> "Full access: tap to browse"
                safGranted -> "Folder access granted: tap to browse"
                else -> "Not granted: tap to choose a folder"
            }
            SettingsItem(title = v.label, subtitle = status, icon = icon, onClick = if (v.isMounted) ({ access.openVolume(v) }) else null)
        }
    }
}
