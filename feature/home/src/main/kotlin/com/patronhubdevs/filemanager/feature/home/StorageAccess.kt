package com.patronhubdevs.filemanager.feature.home

import android.Manifest
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.patronhubdevs.filemanager.core.filesystem.MediaKind
import com.patronhubdevs.filemanager.core.filesystem.SafTreeIds
import com.patronhubdevs.filemanager.core.filesystem.StorageVolumeInfo
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.AllFilesPolicy

/**
 * All permission / SAF-grant flows used by the dashboard and the Browse tab, in one place.
 * Behavior is unchanged from the previous HomeScreen: scoped storage is respected, grants are
 * persisted by [HomeViewModel.onTreeGranted]. When the optional All files access is granted, volumes open by
 * direct path; otherwise (and always as the fallback) the SAF flow below is used unchanged.
 */
@Stable
class StorageAccess internal constructor(
    val openVolume: (StorageVolumeInfo) -> Unit,
    val openMedia: (MediaKind) -> Unit,
    val addFolder: () -> Unit,
    val pickDownloads: () -> Unit,
    val openGrantedRoot: (SafRoot) -> Unit,
)

@Composable
fun rememberStorageAccess(state: HomeUiState, viewModel: HomeViewModel, actions: HomeActions): StorageAccess {
    val current by rememberUpdatedState(state)
    val act by rememberUpdatedState(actions)

    // Volume the user tapped; after a successful grant we open it straight away.
    var pendingVolume by remember { mutableStateOf<StorageVolumeInfo?>(null) }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val volume = pendingVolume
        pendingVolume = null
        if (uri != null) {
            val doc = viewModel.onTreeGranted(uri)
            val onTappedVolume = volume != null && SafTreeIds.isOnVolume(DocumentsContract.getTreeDocumentId(uri), volume.safVolumeId)
            if (doc != null && onTappedVolume) act.openBrowser(doc.toString(), volume!!.label)
        }
    }

    var pendingKind by remember { mutableStateOf<MediaKind?>(null) }
    val mediaPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val kind = pendingKind
        if (kind != null && grants.values.any { it }) act.openBrowser(kind.route, kind.label)
    }

    return remember(pickTree, mediaPerms) {
        StorageAccess(
            openVolume = { v ->
                val grant = current.volumeGrants[v.safVolumeId]
                val root = v.fullRoot
                if (root != null && AllFilesPolicy.useDirectPath(current.fullAccess, true, v.isMounted)) {
                    // Option B: All files access granted -> real filesystem path.
                    act.openBrowser(root.value, v.label)
                } else if (grant != null) {
                    act.openBrowser(DocumentsContract.buildDocumentUriUsingTree(grant, DocumentsContract.getTreeDocumentId(grant)).toString(), v.label)
                } else {
                    pendingVolume = v
                    pickTree.launch(DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", SafTreeIds.rootDocId(v.safVolumeId)))
                }
            },
            openMedia = { kind ->
                pendingKind = kind
                val perms = if (Build.VERSION.SDK_INT >= 33) when (kind) {
                    MediaKind.IMAGES -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                    MediaKind.VIDEOS -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
                    MediaKind.AUDIO -> arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
                    else -> emptyArray()
                } else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                if (perms.isEmpty()) act.openBrowser(kind.route, kind.label) else mediaPerms.launch(perms)
            },
            addFolder = { pendingVolume = null; pickTree.launch(null) },
            // Initial location hint = Download folder. Android 11+ forbids granting the Download ROOT
            // itself via the tree picker; a subfolder works. The user still chooses and confirms.
            pickDownloads = {
                pendingVolume = null
                pickTree.launch(DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download"))
            },
            openGrantedRoot = { r ->
                act.openBrowser(DocumentsContract.buildDocumentUriUsingTree(r.uri, DocumentsContract.getTreeDocumentId(r.uri)).toString(), r.label)
            },
        )
    }
}

/** First place a search can start from: a volume-wide grant, any granted folder, then the app folder. */
internal fun searchStart(state: HomeUiState): String? {
    state.volumeGrants.values.firstOrNull()?.let { return DocumentsContract.buildDocumentUriUsingTree(it, DocumentsContract.getTreeDocumentId(it)).toString() }
    state.safRoots.firstOrNull()?.let { return DocumentsContract.buildDocumentUriUsingTree(it.uri, DocumentsContract.getTreeDocumentId(it.uri)).toString() }
    return state.volumes.firstOrNull { it.isMounted }?.appDir?.value
}

