package com.patronhubdevs.filemanager.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * All entities reference files by an opaque [uri] string (file:// path or SAF content:// URI).
 * The filesystem remains the source of truth; rows are only metadata and may point at files
 * that have since moved or vanished, so readers must tolerate missing targets.
 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val isDirectory: Boolean,
    val addedAt: Long,
)

/** Saved locations (SAF roots, folders the user pinned). */
@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val uri: String,
    val label: String,
    val addedAt: Long,
)

@Entity(tableName = "recent_files", indices = [Index("openedAt")])
data class RecentFileEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val mimeType: String?,
    val openedAt: Long,
)

enum class OperationType { COPY, MOVE, DELETE, RENAME, CREATE, ZIP, UNZIP, TRASH, RESTORE }
enum class OperationStatus { SUCCESS, PARTIAL, FAILED, CANCELLED }

@Entity(tableName = "operation_history", indices = [Index("finishedAt")])
data class OperationHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: OperationType,
    val status: OperationStatus,
    val itemCount: Int,
    val failedCount: Int,
    val summary: String,
    val finishedAt: Long,
)

/**
 * Trash metadata. The payload lives in app-private storage under [trashPath]; [originalUri] is
 * where it is restored to. If the original parent is gone, restore falls back to a user-chosen
 * destination.
 */
@Entity(tableName = "trash", indices = [Index("deletedAt")])
data class TrashEntity(
    @PrimaryKey val id: String,
    val originalUri: String,
    val originalName: String,
    val trashPath: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val deletedAt: Long,
)

/** Saved SMB server profiles. The password is NOT stored here; see CredentialStore. */
@Entity(tableName = "network_profiles")
data class NetworkProfileEntity(
    @PrimaryKey val id: String,
    val label: String,
    val host: String,
    val port: Int,
    val share: String,
    val username: String,
    val domain: String,
    val createdAt: Long,
)
