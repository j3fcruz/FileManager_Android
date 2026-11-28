package com.patronhubdevs.filemanager.feature.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.database.FileMetaRepository
import com.patronhubdevs.filemanager.core.database.RecentFileEntity
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.EmptyState
import com.patronhubdevs.filemanager.core.designsystem.LoadingState
import com.patronhubdevs.filemanager.core.designsystem.SettingsDivider
import com.patronhubdevs.filemanager.core.designsystem.SettingsGroup
import com.patronhubdevs.filemanager.core.designsystem.SettingsItem
import com.patronhubdevs.filemanager.core.designsystem.Spacing
import com.patronhubdevs.filemanager.core.filesystem.StorageVolumeInfo
import com.patronhubdevs.filemanager.core.filesystem.VolumeKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * "Browse" tab: every place files can be opened from, as a plain list. Reuses the dashboard's
 * real volume discovery and SAF grant flow ([rememberStorageAccess]); no new storage logic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val access = rememberStorageAccess(s, viewModel, actions)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    Scaffold(topBar = { AppTopBar(title = "Browse") }) { pad ->
        if (s.loadingVolumes) { LoadingState(Modifier.padding(pad)); return@Scaffold }
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxWidth().padding(horizontal = Spacing.lg).verticalScroll(rememberScrollState())) {
                SettingsGroup("Storage") {
                    s.volumes.forEachIndexed { i, v ->
                        if (i > 0) SettingsDivider()
                        val granted = s.volumeGrants.containsKey(v.safVolumeId)
                        SettingsItem(
                            title = v.label,
                            subtitle = when {
                                !v.isMounted -> "Not mounted"
                                v.totalBytes > 0 -> "${Formatters.size(v.freeBytes)} free of ${Formatters.size(v.totalBytes)}" + if (granted || s.fullAccess) "" else " · tap to grant access"
                                else -> "Usage unavailable"
                            },
                            icon = volumeIcon(v),
                            onClick = if (v.isMounted) ({ access.openVolume(v) }) else null,
                            trailing = { Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        )
                    }
                    SettingsDivider()
                    SettingsItem(title = "Add folder access", subtitle = "Choose a folder, SD card or USB location", icon = Icons.Outlined.CreateNewFolder, onClick = access.addFolder)
                }
                if (s.safRoots.isNotEmpty()) {
                    SettingsGroup("Granted folders") {
                        s.safRoots.forEachIndexed { i, r ->
                            if (i > 0) SettingsDivider()
                            SettingsItem(
                                title = r.label, icon = Icons.Outlined.SdCard, onClick = { access.openGrantedRoot(r) },
                                trailing = { IconButton(onClick = { viewModel.revokeTree(r) }) { Icon(Icons.Outlined.Delete, "Remove access to ${r.label}") } },
                            )
                        }
                    }
                }
                SettingsGroup("More locations") {
                    SettingsItem(title = "Network storage", subtitle = "SMB shares", icon = Icons.Outlined.Lan, onClick = actions.openNetwork)
                    SettingsDivider()
                    SettingsItem(title = "Private folder", subtitle = "Encrypted, locked storage", icon = Icons.Outlined.Lock, onClick = actions.openVault)
                    SettingsDivider()
                    SettingsItem(title = "Trash", subtitle = "${s.trashCount} item(s)", icon = Icons.Outlined.Delete, onClick = actions.openTrash)
                }
            }
        }
    }
}

private fun volumeIcon(v: StorageVolumeInfo): ImageVector = when (v.kind) {
    VolumeKind.SD_CARD -> Icons.Outlined.SdCard
    VolumeKind.USB -> Icons.Outlined.Usb
    else -> Icons.Outlined.Smartphone
}

@HiltViewModel
class RecentViewModel @Inject constructor(meta: FileMetaRepository) : ViewModel() {
    val items: StateFlow<List<RecentFileEntity>?> = meta.observeRecents(100)
        .stateIn<List<RecentFileEntity>?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** "Recent" tab: files the user opened in this app, newest first (null = still loading). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentScreen(onOpen: (RecentFileEntity) -> Unit, vm: RecentViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(title = "Recent") }) { pad ->
        val list = items
        when {
            list == null -> LoadingState(Modifier.padding(pad))
            list.isEmpty() -> EmptyState("No recent files", "Files you open appear here.", Icons.Outlined.History, Modifier.padding(pad))
            else -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxWidth()) {
                    items(list, key = { it.uri }) { r ->
                        SettingsItem(title = r.name, subtitle = Formatters.date(r.openedAt), icon = Icons.Outlined.History, onClick = { onOpen(r) })
                        SettingsDivider()
                    }
                }
            }
        }
    }
}
