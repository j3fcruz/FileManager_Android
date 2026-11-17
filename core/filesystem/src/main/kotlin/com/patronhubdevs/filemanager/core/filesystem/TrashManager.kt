package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.database.TrashDao
import com.patronhubdevs.filemanager.core.database.TrashEntity
import com.patronhubdevs.filemanager.core.filesystem.ops.CancellationCheck
import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionPolicy
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import com.patronhubdevs.filemanager.core.filesystem.ops.ItemFailure
import com.patronhubdevs.filemanager.core.filesystem.ops.OperationReport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * App-managed trash in app-private storage. "Move to trash" = copy into trash dir, verify, delete
 * original (via FileOperations.move), then record metadata. Payload files are the source of
 * truth; rows whose payload vanished are pruned on read.
 *
 * Note: items trashed from SAF locations are copied into private storage, which consumes app
 * storage; the UI should say so and offer permanent delete for very large items.
 */
class TrashManager(
    private val trashRoot: File,
    private val dao: TrashDao,
    private val ops: FileOperations,
    private val io: CoroutineDispatcher,
) {
    init { trashRoot.mkdirs() }

    suspend fun moveToTrash(items: List<FileItem>, cancel: CancellationCheck): OperationReport = withContext(io) {
        var ok = 0
        val failures = mutableListOf<ItemFailure>()
        var cancelled = false
        for (item in items) {
            if (cancel.isCancelled()) { cancelled = true; break }
            val id = UUID.randomUUID().toString()
            val slot = File(trashRoot, id).also { it.mkdirs() }
            val report = ops.move(
                listOf(item), FileRef.local(slot.absolutePath), CollisionPolicy.RENAME,
                { CollisionPolicy.RENAME }, { }, cancel,
            )
            if (report.isCompleteSuccess) {
                dao.insert(
                    TrashEntity(
                        id = id,
                        originalUri = item.ref.value,
                        originalName = item.name,
                        trashPath = File(slot, item.name).absolutePath,
                        sizeBytes = item.sizeBytes,
                        isDirectory = item.isDirectory,
                        deletedAt = System.currentTimeMillis(),
                    ),
                )
                ok++
            } else {
                slot.deleteRecursively()
                if (report.cancelled) { cancelled = true; break }
                failures += report.failures.ifEmpty { listOf(ItemFailure(item.name, FileError.Io("Could not move to trash"))) }
            }
        }
        OperationReport(ok, 0, failures, cancelled)
    }

    /** Restores to the original parent when it still exists, otherwise to [fallbackDir]. */
    suspend fun restore(entry: TrashEntity, fallbackDir: FileRef?, cancel: CancellationCheck): AppResult<Unit> =
        withContext(io) {
            val payload = File(entry.trashPath)
            if (!payload.exists()) {
                dao.delete(entry.id)
                return@withContext AppResult.Failure(FileError.NotFound(entry.originalName))
            }
            val originalParent = parentOfOriginal(entry.originalUri)
            val dest = originalParent?.takeIf { dirExists(it) } ?: fallbackDir
                ?: return@withContext AppResult.Failure(
                    FileError.InvalidOperation("Original folder no longer exists; choose where to restore"),
                )
            val item = FileItem(
                FileRef.local(payload.absolutePath), payload.name, payload.isDirectory,
                payload.length(), payload.lastModified(), null,
            )
            val r = ops.move(listOf(item), dest, CollisionPolicy.RENAME, { CollisionPolicy.RENAME }, { }, cancel)
            if (r.isCompleteSuccess) {
                File(entry.trashPath).parentFile?.deleteRecursively()
                dao.delete(entry.id)
                AppResult.Success(Unit)
            } else {
                AppResult.Failure(r.failures.firstOrNull()?.error ?: FileError.Cancelled)
            }
        }

    suspend fun deleteForever(entry: TrashEntity): Boolean = withContext(io) {
        val slot = File(entry.trashPath).parentFile
        val gone = slot == null || !slot.exists() || slot.deleteRecursively()
        if (gone) dao.delete(entry.id)
        gone
    }

    suspend fun empty(): OperationReport = withContext(io) {
        var ok = 0
        val failures = mutableListOf<ItemFailure>()
        for (e in dao.getAll()) {
            if (deleteForever(e)) ok++ else failures += ItemFailure(e.originalName, FileError.Io("Could not delete"))
        }
        OperationReport(ok, 0, failures, false)
    }

    private fun parentOfOriginal(uri: String): FileRef? =
        if (uri.startsWith("content://")) null // SAF parent unknown; fall back to chosen folder
        else File(uri).parentFile?.let { FileRef.local(it.absolutePath) }

    private fun dirExists(ref: FileRef): Boolean = File(ref.value).isDirectory
}
