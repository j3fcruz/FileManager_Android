package com.patronhubdevs.filemanager.feature.home

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.designsystem.BrandMark
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.IconSize
import com.patronhubdevs.filemanager.core.designsystem.LoadingState
import com.patronhubdevs.filemanager.core.designsystem.SectionHeader
import com.patronhubdevs.filemanager.core.designsystem.SettingsDivider
import com.patronhubdevs.filemanager.core.designsystem.SettingsGroup
import com.patronhubdevs.filemanager.core.designsystem.SettingsItem
import com.patronhubdevs.filemanager.core.designsystem.Spacing
import com.patronhubdevs.filemanager.core.designsystem.StorageCategoryItem
import com.patronhubdevs.filemanager.core.designsystem.StorageOverviewCard
import com.patronhubdevs.filemanager.core.designsystem.isWideLayout
import com.patronhubdevs.filemanager.core.filesystem.MediaKind
import com.patronhubdevs.filemanager.core.filesystem.StorageVolumeInfo
import com.patronhubdevs.filemanager.core.filesystem.VolumeKind

data class HomeActions(
    val openBrowser: (ref: String, label: String) -> Unit,
    val openPreview: (ref: String) -> Unit,
    val openTrash: () -> Unit,
    val openNetwork: () -> Unit,
    val openVault: () -> Unit,
    val openSettings: () -> Unit,
    val openFavorites: () -> Unit,
    val openSearch: (ref: String) -> Unit = {},
    val openRecent: () -> Unit = {},
)

/** Dashboard: real storage statistics, categories, quick access and recent files. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(actions: HomeActions, viewModel: HomeViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val access = rememberStorageAccess(s, viewModel, actions)
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    LaunchedEffect(Unit) { viewModel.refresh() } // pick up SD/USB changes and new grants when returning

    var searchHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(searchHint) { searchHint?.let { snackbar.showSnackbar(it); searchHint = null } }
    fun startSearch() {
        val start = searchStart(s)
        if (start != null) actions.openSearch(start) else searchHint = "Grant access to a folder first, then search it."
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            AppTopBar(
                title = "PatronHubDevs",
                subtitle = "File Manager",
                leading = { BrandMark(Modifier.padding(start = Spacing.lg, end = Spacing.sm)) },
                actions = {
                    IconButton(onClick = ::startSearch) { Icon(Icons.Outlined.Search, "Search") }
                    IconButton(onClick = actions.openSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                },
            )
        },
    ) { pad ->
        if (s.loadingVolumes) { LoadingState(Modifier.padding(pad)); return@Scaffold }
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item { SectionHeader("Storage") }
                items(s.volumes, key = { it.label + it.kind }) { v ->
                    val granted = s.volumeGrants.containsKey(v.safVolumeId)
                    val appDir = v.appDir?.takeIf { v.isMounted }
                    val footer: (@Composable () -> Unit)? = if (appDir != null) {
                        { TextButton(onClick = { actions.openBrowser(appDir.value, "${v.label} (app folder)") }) { Text("Open app-private folder") } }
                    } else null
                    StorageOverviewCard(
                        label = v.label,
                        icon = volumeIcon(v),
                        usageText = if (v.totalBytes > 0) {
                            "${Formatters.size(v.usedBytes)} used of ${Formatters.size(v.totalBytes)} · ${Formatters.size(v.freeBytes)} free"
                        } else if (v.isMounted) "Usage unavailable" else "Not mounted",
                        usedFraction = if (v.totalBytes > 0) v.usedFraction else 0f,
                        hint = volumeHint(v, granted),
                        enabled = v.isMounted,
                        onClick = { access.openVolume(v) },
                        footer = footer,
                    )
                }
                item {
                    OutlinedButton(onClick = access.addFolder) {
                        Icon(Icons.Outlined.CreateNewFolder, null, Modifier.size(IconSize.sm))
                        Text("  Add folder access", maxLines = 1)
                    }
                }

                item { SectionHeader("Categories") }
                item {
                    val perRow = if (isWideLayout()) 6 else 3
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        maxItemsInEachRow = perRow,
                    ) {
                        StorageCategoryItem(Icons.Outlined.Image, "Images", Modifier.weight(1f)) { access.openMedia(MediaKind.IMAGES) }
                        StorageCategoryItem(Icons.Outlined.VideoFile, "Videos", Modifier.weight(1f)) { access.openMedia(MediaKind.VIDEOS) }
                        StorageCategoryItem(Icons.Outlined.AudioFile, "Audio", Modifier.weight(1f)) { access.openMedia(MediaKind.AUDIO) }
                        StorageCategoryItem(Icons.Outlined.Description, "Documents", Modifier.weight(1f)) { access.openMedia(MediaKind.DOCUMENTS) }
                        StorageCategoryItem(Icons.Outlined.Download, "Downloads", Modifier.weight(1f)) { access.pickDownloads() }
                        StorageCategoryItem(Icons.Outlined.Android, "APKs", Modifier.weight(1f)) { access.openMedia(MediaKind.APKS) }
                    }
                }

                item {
                    SettingsGroup("Quick access", Modifier.padding(horizontal = 0.dp)) {
                        QuickRow(Icons.Outlined.Star, "Favorites", s.favorites.size.toString(), actions.openFavorites)
                        SettingsDivider()
                        QuickRow(Icons.Outlined.Delete, "Trash", s.trashCount.toString(), actions.openTrash)
                        SettingsDivider()
                        QuickRow(Icons.Outlined.Lock, "Private folder", null, actions.openVault)
                        SettingsDivider()
                        QuickRow(Icons.Outlined.Lan, "Network storage", null, actions.openNetwork)
                    }
                }

                if (s.safRoots.isNotEmpty()) {
                    item { SectionHeader("Granted folders") }
                    item {
                        SettingsGroup("", Modifier.padding(horizontal = 0.dp)) {
                            s.safRoots.forEachIndexed { i, r ->
                                if (i > 0) SettingsDivider()
                                SettingsItem(
                                    title = r.label, icon = Icons.Outlined.SdCard, onClick = { access.openGrantedRoot(r) },
                                    trailing = { IconButton(onClick = { viewModel.revokeTree(r) }) { Icon(Icons.Outlined.Delete, "Remove access to ${r.label}") } },
                                )
                            }
                        }
                    }
                }

                if (s.recents.isNotEmpty()) {
                    item { SectionHeader("Recent files", action = { TextButton(onClick = actions.openRecent) { Text("See all") } }) }
                    item {
                        SettingsGroup("", Modifier.padding(horizontal = 0.dp)) {
                            s.recents.take(5).forEachIndexed { i, r ->
                                if (i > 0) SettingsDivider()
                                SettingsItem(title = r.name, subtitle = Formatters.date(r.openedAt), onClick = { actions.openPreview(r.uri) })
                            }
                        }
                    }
                }

                if (s.bookmarks.isNotEmpty()) {
                    item { SectionHeader("Bookmarks") }
                    item {
                        SettingsGroup("", Modifier.padding(horizontal = 0.dp)) {
                            s.bookmarks.forEachIndexed { i, b ->
                                if (i > 0) SettingsDivider()
                                SettingsItem(title = b.label, icon = Icons.Outlined.Star, onClick = { actions.openBrowser(b.uri, b.label) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickRow(icon: ImageVector, title: String, count: String?, onClick: () -> Unit) {
    SettingsItem(
        title = title, icon = icon, onClick = onClick,
        trailing = {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                if (count != null) Text(count, style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(Icons.Outlined.ChevronRight, null, tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

private fun volumeIcon(v: StorageVolumeInfo): ImageVector = when (v.kind) {
    VolumeKind.SD_CARD -> Icons.Outlined.SdCard
    VolumeKind.USB -> Icons.Outlined.Usb
    else -> Icons.Outlined.Smartphone
}

private fun volumeHint(v: StorageVolumeInfo, granted: Boolean): String? = when {
    !v.isMounted -> null
    granted -> "Access granted. Tap to browse."
    v.kind == VolumeKind.INTERNAL && Build.VERSION.SDK_INT >= 30 ->
        "Tap to choose a folder (e.g. DCIM, Documents, Music). Android 11+ does not allow granting the whole internal storage."
    else -> "Tap to grant access to this volume."
}
