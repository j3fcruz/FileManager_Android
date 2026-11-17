package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.common.runFileCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

sealed interface ListingEvent {
    /** Raw (unsorted) batch so the UI can show first results of a huge folder immediately. */
    data class Batch(val items: List<FileItem>, val totalSoFar: Int) : ListingEvent
    data class Complete(val total: Int) : ListingEvent
    data class Failed(val error: FileError) : ListingEvent
}

/** Reads directories on an IO dispatcher and emits incrementally. Filesystem is the source of truth. */
class DirectoryRepository(
    private val router: BackendRouter,
    private val io: CoroutineDispatcher,
) {
    fun list(dir: FileRef, batchSize: Int = 500): Flow<ListingEvent> = channelFlow {
        val backend = router.backendFor(dir)
        val buffer = ArrayList<FileItem>(batchSize)
        var total = 0
        val result = runFileCatching(dir.value) {
            backend.listChildren(dir) { item ->
                // Cooperative cancel: collector gone (navigated away) => stop walking.
                if (!isActive) throw kotlinx.coroutines.CancellationException("collector cancelled")
                buffer += item
                total++
                if (buffer.size >= batchSize) {
                    trySendBlocking(ListingEvent.Batch(buffer.toList(), total))
                    buffer.clear()
                }
            }
        }
        when (result) {
            is AppResult.Success -> {
                if (buffer.isNotEmpty()) send(ListingEvent.Batch(buffer.toList(), total))
                send(ListingEvent.Complete(total))
            }
            is AppResult.Failure -> send(ListingEvent.Failed(result.error))
        }
    }.flowOn(io)

    suspend fun stat(ref: FileRef): FileItem? = withContext(io) {
        runCatching { router.backendFor(ref).stat(ref) }.getOrNull()
    }

    /**
     * Recursive filename search below [root]. Bounded depth/results so it stays responsive on
     * low-memory devices. Emits matches as found.
     */
    fun search(
        root: FileRef,
        query: String,
        showHidden: Boolean,
        maxResults: Int = 2000,
        maxDepth: Int = 12,
    ): Flow<FileItem> = channelFlow {
        val q = query.trim()
        if (q.isEmpty()) return@channelFlow
        var found = 0
        fun walk(dir: FileRef, depth: Int) {
            if (!isActive || found >= maxResults || depth > maxDepth) return
            val kids = ArrayList<FileItem>()
            runCatching { router.backendFor(dir).listChildren(dir) { kids += it } }
            for (k in kids) {
                if (!isActive || found >= maxResults) return
                if (!showHidden && k.isHidden) continue
                if (k.name.contains(q, ignoreCase = true)) {
                    found++
                    trySendBlocking(k)
                }
                if (k.isDirectory) walk(k.ref, depth + 1)
            }
        }
        walk(root, 0)
    }.flowOn(io)
}
