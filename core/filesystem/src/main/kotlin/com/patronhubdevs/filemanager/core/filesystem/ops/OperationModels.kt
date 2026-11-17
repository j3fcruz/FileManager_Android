package com.patronhubdevs.filemanager.core.filesystem.ops

import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.filesystem.FileRef

enum class CollisionPolicy { ASK, OVERWRITE, RENAME, SKIP }

/** Raised to the UI when policy is ASK and a destination already exists. */
data class Collision(val source: FileRef, val sourceName: String, val existingName: String)

data class OperationProgress(
    val currentName: String,
    val itemsDone: Int,
    val itemsTotal: Int,
    val bytesDone: Long,
    val bytesTotal: Long,
)

data class ItemFailure(val name: String, val error: FileError)

/** Honest outcome: partial failures are reported, never folded into "success". */
data class OperationReport(
    val succeeded: Int,
    val skipped: Int,
    val failures: List<ItemFailure>,
    val cancelled: Boolean,
) {
    val isCompleteSuccess: Boolean get() = failures.isEmpty() && !cancelled
    val isPartial: Boolean get() = (succeeded > 0 || skipped > 0) && (failures.isNotEmpty() || cancelled)
}

/** Callback so the engine stays UI-agnostic. Called on the worker thread. */
fun interface CollisionResolver {
    /** Must return a concrete policy (never ASK). May block until the user answers. */
    fun resolve(collision: Collision): CollisionPolicy
}

fun interface ProgressListener {
    fun onProgress(progress: OperationProgress)
}

/** Cooperative cancellation checked between buffers so huge files stop promptly. */
fun interface CancellationCheck {
    fun isCancelled(): Boolean
}
