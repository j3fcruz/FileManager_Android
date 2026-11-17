package com.patronhubdevs.filemanager.core.database

import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** Favorites, bookmarks, recents and operation history. Rows are hints; the filesystem wins. */
@Singleton
class FileMetaRepository @Inject constructor(
    private val favorites: FavoriteDao,
    private val bookmarks: BookmarkDao,
    private val recents: RecentFileDao,
    private val history: OperationHistoryDao,
) {
    fun observeFavorites(): Flow<List<FavoriteEntity>> = favorites.observeAll()
    fun observeIsFavorite(uri: String): Flow<Boolean> = favorites.observeIsFavorite(uri)

    suspend fun toggleFavorite(uri: String, name: String, isDirectory: Boolean, currentlyFavorite: Boolean) {
        if (currentlyFavorite) favorites.delete(uri)
        else favorites.upsert(FavoriteEntity(uri, name, isDirectory, System.currentTimeMillis()))
    }

    suspend fun removeFavorite(uri: String) = favorites.delete(uri)

    /** Keep favorites pointing at the right file after an in-app rename. */
    suspend fun onRenamed(oldUri: String, newUri: String, newName: String) = favorites.rekey(oldUri, newUri, newName)

    fun observeBookmarks(): Flow<List<BookmarkEntity>> = bookmarks.observeAll()
    suspend fun addBookmark(uri: String, label: String) =
        bookmarks.upsert(BookmarkEntity(uri, label, System.currentTimeMillis()))
    suspend fun removeBookmark(uri: String) = bookmarks.delete(uri)

    fun observeRecents(limit: Int = 50): Flow<List<RecentFileEntity>> = recents.observeRecent(limit)
    suspend fun markOpened(uri: String, name: String, mime: String?) {
        recents.upsert(RecentFileEntity(uri, name, mime, System.currentTimeMillis()))
        recents.trimTo(MAX_RECENTS)
    }
    suspend fun forgetRecent(uri: String) = recents.delete(uri)
    suspend fun clearRecents() = recents.clear()

    fun observeHistory(limit: Int = 100): Flow<List<OperationHistoryEntity>> = history.observeRecent(limit)
    suspend fun recordOperation(type: OperationType, status: OperationStatus, items: Int, failed: Int, summary: String) {
        history.insert(OperationHistoryEntity(type = type, status = status, itemCount = items, failedCount = failed, summary = summary, finishedAt = System.currentTimeMillis()))
        history.trimTo(MAX_HISTORY)
    }

    private companion object {
        const val MAX_RECENTS = 200
        const val MAX_HISTORY = 500
    }
}
