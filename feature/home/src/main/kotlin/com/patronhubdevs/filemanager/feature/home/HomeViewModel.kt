package com.patronhubdevs.filemanager.feature.home

import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.database.BookmarkEntity
import com.patronhubdevs.filemanager.core.database.FavoriteEntity
import com.patronhubdevs.filemanager.core.database.FileMetaRepository
import com.patronhubdevs.filemanager.core.database.RecentFileEntity
import com.patronhubdevs.filemanager.core.database.TrashDao
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.IoDispatcher
import com.patronhubdevs.filemanager.core.filesystem.SafPermissionStore
import com.patronhubdevs.filemanager.core.filesystem.SafTreeIds
import com.patronhubdevs.filemanager.core.filesystem.StorageVolumeInfo
import com.patronhubdevs.filemanager.core.filesystem.StorageVolumes
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.AllFilesAccess
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.AllFilesState
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SafRoot(val uri: Uri, val label: String)

/** Volume-wide grants keyed by SAF volume id ("primary" / UUID) plus transient UI state. */
private data class StorageSnapshot(
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val roots: List<SafRoot> = emptyList(),
    val volumeGrants: Map<String, Uri> = emptyMap(),
    val loading: Boolean = true,
    val message: String? = null,
)

data class HomeUiState(
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val safRoots: List<SafRoot> = emptyList(),
    val recents: List<RecentFileEntity> = emptyList(),
    val favorites: List<FavoriteEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val trashCount: Int = 0,
    val volumeGrants: Map<String, Uri> = emptyMap(),
    val message: String? = null,
    val loadingVolumes: Boolean = true,
    val privateRoot: FileRef? = null,
    /** Optional All files access is currently granted (volumes then open by direct path). */
    val fullAccess: Boolean = false,
    /** First-run onboarding should be shown (never true again once it was displayed). */
    val showOnboarding: Boolean = false,
    /** null until the stored value has been read (hint stays hidden until then). */
    val howToHintDismissed: Boolean? = null,
) {
    val showHowToHint: Boolean get() = HowToHintPolicy.shouldShow(howToHintDismissed, loadingVolumes, showOnboarding)
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val volumes: StorageVolumes,
    private val saf: SafPermissionStore,
    /** Optional full-storage capability; SAF below stays fully functional when it is off. */
    val allFiles: AllFilesAccess,
    meta: FileMetaRepository,
    trash: TrashDao,
    private val settings: SettingsRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    private val storage = MutableStateFlow(StorageSnapshot())

    private val storageAndAccess = combine(storage, allFiles.state, settings.howToHintDismissed) { st, af, hint -> Triple(st, af, hint) }

    val state: StateFlow<HomeUiState> = combine(
        storageAndAccess, meta.observeRecents(10), meta.observeFavorites(), meta.observeBookmarks(), trash.observeCount(),
    ) { (st, af, hint), recents, favs, bms, trashCount ->
        HomeUiState(
            st.volumes, st.roots, recents, favs, bms, trashCount, st.volumeGrants, st.message, st.loading, volumes.privateRoot(),
            fullAccess = af.granted, showOnboarding = af.showOnboarding, howToHintDismissed = hint,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init { refresh() }

    /** Re-reads real volumes and still-valid SAF grants (e.g. after USB/SD insert or grant). Runs on IO. */
    fun refresh() = viewModelScope.launch {
        val snap = withContext(io) {
            // Re-read the OS permission first: the user may have toggled it in Settings while we were paused.
            allFiles.refresh()
            val v = runCatching { volumes.discover(fullAccess = allFiles.state.value.granted) }.getOrDefault(emptyList())
            val trees = runCatching { saf.persistedTrees() }.getOrDefault(emptyList())
            val grants = trees.mapNotNull { t ->
                val id = runCatching { DocumentsContract.getTreeDocumentId(t) }.getOrNull() ?: return@mapNotNull null
                if (SafTreeIds.isVolumeRoot(id)) SafTreeIds.volumeOf(id) to t else null
            }.toMap()
            StorageSnapshot(v, trees.map { SafRoot(it, labelOf(it)) }, grants, loading = false)
        }
        val revoked = allFiles.state.value.revokedNotice
        if (revoked) allFiles.consumeRevokedNotice()
        storage.update {
            snap.copy(
                message = if (revoked) "All files access was turned off. Folder access still works; pick folders from Storage access." else it.message,
            )
        }
    }

    /** Persists the grant; returns the document URI to browse, or null if the provider refused it. */
    fun onTreeGranted(uri: Uri): Uri? {
        val ok = saf.persist(uri)
        if (!ok) storage.update { it.copy(message = "Android did not allow permanent access to that folder. Choose a different folder.") }
        refresh()
        return if (ok) DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)) else null
    }

    fun dismissHowToHint() { viewModelScope.launch { settings.dismissHowToHint() } }

    fun consumeMessage() = storage.update { it.copy(message = null) }

    fun revokeTree(root: SafRoot) {
        saf.release(root.uri)
        refresh()
    }

    private fun labelOf(tree: Uri): String =
        Uri.decode(tree.lastPathSegment.orEmpty()).substringAfterLast(':').ifBlank { "Storage" }
            .let { if (it.isBlank()) "Storage" else it }
}
