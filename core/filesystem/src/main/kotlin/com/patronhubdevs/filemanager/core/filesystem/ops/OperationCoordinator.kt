package com.patronhubdevs.filemanager.core.filesystem.ops

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.database.FileMetaRepository
import com.patronhubdevs.filemanager.core.database.OperationStatus
import com.patronhubdevs.filemanager.core.database.OperationType
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.TrashManager
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

data class RunningOperation(
    val type: OperationType,
    val title: String,
    val progress: OperationProgress?,
)

data class OperationResult(val type: OperationType, val title: String, val report: OperationReport, val extra: String? = null) {
    /** Single honest line for the UI. Never says "success" when anything failed. */
    fun summary(): String = when {
        report.cancelled -> "Cancelled after ${report.succeeded} item(s)"
        report.failures.isEmpty() -> "$title: ${report.succeeded} done" + if (report.skipped > 0) ", ${report.skipped} skipped" else ""
        report.succeeded == 0 -> "$title failed: ${report.failures.first().error.message}"
        else -> "$title partly done: ${report.succeeded} ok, ${report.failures.size} failed (${report.failures.first().name}: ${report.failures.first().error.message})"
    }
}

class CollisionPrompt(val collision: Collision, internal val answer: CompletableDeferred<Pair<CollisionPolicy, Boolean>>) {
    fun resolve(policy: CollisionPolicy, applyToAll: Boolean) { answer.complete(policy to applyToAll) }
}

/**
 * App-scoped runner. Operations outlive screens/ViewModels, expose progress, support
 * cancellation and interactive collision prompts, and are recorded in operation history.
 *
 * Limitation (documented): this is an in-process runner. If Android kills the process the
 * operation stops; temp-file-then-rename guarantees no corrupt destination, but the job is not
 * resumed. A WorkManager/foreground-service host for very large jobs is future work.
 */
class OperationCoordinator(
    private val ops: FileOperations,
    private val zip: ZipEngine,
    private val trash: TrashManager,
    private val meta: FileMetaRepository,
    private val io: CoroutineDispatcher,
) {
    private val scope = CoroutineScope(SupervisorJob() + io)
    private var job: Job? = null
    private val flight = SingleFlight()
    @Volatile private var cancelFlag = false

    private val _running = MutableStateFlow<RunningOperation?>(null)
    val running: StateFlow<RunningOperation?> = _running.asStateFlow()

    private val _prompt = MutableStateFlow<CollisionPrompt?>(null)
    val prompt: StateFlow<CollisionPrompt?> = _prompt.asStateFlow()

    private val _results = MutableStateFlow<OperationResult?>(null)
    val lastResult: StateFlow<OperationResult?> = _results.asStateFlow()

    fun consumeResult() { _results.value = null }
    fun cancel() { cancelFlag = true; _prompt.value?.resolve(CollisionPolicy.SKIP, true) }

    val isBusy: Boolean get() = flight.isActive

    private val cancelCheck = CancellationCheck { cancelFlag }

    private fun start(type: OperationType, title: String, body: suspend () -> OperationResult): Boolean {
        if (!flight.tryAcquire()) return false // atomic: one job at a time keeps IO predictable on low-end devices
        cancelFlag = false
        _running.value = RunningOperation(type, title, null)
        job = scope.launch {
            try {
                val result = try {
                    body()
                } catch (e: CancellationException) {
                    throw e // never swallow structured cancellation
                } catch (e: Exception) {
                    OperationResult(type, title, OperationReport(0, 0, listOf(ItemFailure(title, FileError.Io(e.message ?: "Unexpected error", e))), false))
                }
                val r = result.report
                val status = when {
                    r.cancelled -> OperationStatus.CANCELLED
                    r.failures.isEmpty() -> OperationStatus.SUCCESS
                    r.succeeded > 0 -> OperationStatus.PARTIAL
                    else -> OperationStatus.FAILED
                }
                runCatching { meta.recordOperation(type, status, r.succeeded + r.failures.size, r.failures.size, result.summary()) }
                _running.value = null
                _results.value = result
            } finally {
                // Always leave a clean state, even if the job was cancelled or threw.
                _running.value = null
                _prompt.value = null
                flight.release()
            }
        }
        return true
    }

    private val progress = ProgressListener { p -> _running.value = _running.value?.copy(progress = p) }

    private fun resolver(initial: CollisionPolicy): CollisionResolver {
        var sticky: CollisionPolicy? = null
        return CollisionResolver { c ->
            sticky ?: run {
                val deferred = CompletableDeferred<Pair<CollisionPolicy, Boolean>>()
                _prompt.value = CollisionPrompt(c, deferred)
                // Worker thread blocks here until the user answers or cancels.
                val (policy, all) = try { runBlocking { deferred.await() } } finally { _prompt.value = null }
                if (all) sticky = policy
                policy
            }
        }
    }

    fun copy(items: List<FileItem>, dest: FileRef, policy: CollisionPolicy = CollisionPolicy.ASK) =
        start(OperationType.COPY, "Copy") {
            OperationResult(OperationType.COPY, "Copy", ops.copy(items, dest, policy, resolver(policy), progress, cancelCheck))
        }

    fun move(items: List<FileItem>, dest: FileRef, policy: CollisionPolicy = CollisionPolicy.ASK) =
        start(OperationType.MOVE, "Move") {
            OperationResult(OperationType.MOVE, "Move", ops.move(items, dest, policy, resolver(policy), progress, cancelCheck))
        }

    fun deletePermanently(items: List<FileItem>) = start(OperationType.DELETE, "Delete") {
        OperationResult(OperationType.DELETE, "Delete", ops.delete(items, cancelCheck))
    }

    fun moveToTrash(items: List<FileItem>) = start(OperationType.TRASH, "Move to trash") {
        OperationResult(OperationType.TRASH, "Move to trash", trash.moveToTrash(items, cancelCheck))
    }

    fun zipItems(items: List<FileItem>, destDir: FileRef, zipName: String) = start(OperationType.ZIP, "Create ZIP") {
        when (val r = zip.create(items, destDir, zipName, progress, cancelCheck)) {
            is AppResult.Success -> OperationResult(OperationType.ZIP, "Create ZIP", OperationReport(1, 0, emptyList(), false))
            is AppResult.Failure -> OperationResult(
                OperationType.ZIP, "Create ZIP",
                OperationReport(0, 0, if (r.error == FileError.Cancelled) emptyList() else listOf(ItemFailure(zipName, r.error)), r.error == FileError.Cancelled),
            )
        }
    }

    fun unzip(archive: FileRef, dest: FileRef, only: Set<String>? = null) = start(OperationType.UNZIP, "Extract") {
        val r = zip.extract(archive, dest, only, progress, cancelCheck)
        val failures = r.error?.let { listOf(ItemFailure("archive", it)) } ?: emptyList()
        OperationResult(OperationType.UNZIP, "Extract", OperationReport(r.extractedFiles, 0, failures, r.cancelled))
    }
}
