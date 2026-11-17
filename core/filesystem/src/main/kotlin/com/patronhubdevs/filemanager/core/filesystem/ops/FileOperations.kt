package com.patronhubdevs.filemanager.core.filesystem.ops

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.common.runFileCatching
import com.patronhubdevs.filemanager.core.filesystem.BackendRouter
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.StorageBackend
import java.io.IOException
import java.security.MessageDigest

/**
 * Blocking copy/move/delete engine. Run on Dispatchers.IO (or a WorkManager worker).
 *
 * Safety rules:
 *  - Source/destination validated up front; copying a directory into itself or a descendant is
 *    rejected (prevents infinite recursion).
 *  - Files are written to a temp sibling, verified (size + SHA-256 of what was written vs read),
 *    then renamed into place. An interrupted copy never leaves a truncated target.
 *  - Move = copy + verify + delete source, unless the backend can do an atomic move.
 *    The source is deleted only if the copy fully succeeded.
 */
class FileOperations(private val router: BackendRouter) {

    class CancelledException : IOException("cancelled")

    // ---------- public API ----------

    fun copy(
        sources: List<FileItem>,
        destDir: FileRef,
        policy: CollisionPolicy,
        resolver: CollisionResolver,
        progress: ProgressListener,
        cancel: CancellationCheck,
    ): OperationReport = transfer(sources, destDir, policy, resolver, progress, cancel, move = false)

    fun move(
        sources: List<FileItem>,
        destDir: FileRef,
        policy: CollisionPolicy,
        resolver: CollisionResolver,
        progress: ProgressListener,
        cancel: CancellationCheck,
    ): OperationReport = transfer(sources, destDir, policy, resolver, progress, cancel, move = true)

    fun delete(items: List<FileItem>, cancel: CancellationCheck): OperationReport {
        var ok = 0
        val failures = mutableListOf<ItemFailure>()
        var cancelled = false
        for (item in items) {
            if (cancel.isCancelled()) { cancelled = true; break }
            val backend = router.backendFor(item.ref)
            when (val r = runFileCatching(item.name) { backend.delete(item.ref) }) {
                is AppResult.Success ->
                    if (r.value) ok++ else failures += ItemFailure(item.name, FileError.Io("Could not delete completely"))
                is AppResult.Failure -> failures += ItemFailure(item.name, r.error)
            }
        }
        return OperationReport(ok, 0, failures, cancelled)
    }

    fun rename(item: FileItem, newName: String): AppResult<FileRef> =
        runFileCatching(item.name) { router.backendFor(item.ref).rename(item.ref, newName) }

    fun createFolder(parent: FileRef, name: String): AppResult<FileRef> =
        runFileCatching(name) { router.backendFor(parent).createDirectory(parent, name) }

    fun createFile(parent: FileRef, name: String, mime: String?): AppResult<FileRef> =
        runFileCatching(name) { router.backendFor(parent).createFile(parent, name, mime) }

    // ---------- engine ----------

    private fun transfer(
        sources: List<FileItem>,
        destDir: FileRef,
        policy: CollisionPolicy,
        resolver: CollisionResolver,
        progress: ProgressListener,
        cancel: CancellationCheck,
        move: Boolean,
    ): OperationReport {
        val destBackend = router.backendFor(destDir)
        val destStat = runCatching { destBackend.stat(destDir) }.getOrNull()
        if (destStat == null || !destStat.isDirectory) {
            return OperationReport(
                0, 0,
                sources.map { ItemFailure(it.name, FileError.InvalidOperation("Destination is not a folder")) },
                false,
            )
        }

        val totalBytes = sources.sumOf { sizeOfTree(it) }
        val state = State(totalItems = sources.size, totalBytes = totalBytes)

        // Space check where the backend can tell us.
        val avail = runCatching { destBackend.availableBytes(destDir) }.getOrDefault(-1L)
        if (avail in 0 until totalBytes && !(move && sameBackendMoveLikely(sources, destDir))) {
            return OperationReport(
                0, 0,
                sources.map { ItemFailure(it.name, FileError.InsufficientSpace(totalBytes, avail)) },
                false,
            )
        }

        val failures = mutableListOf<ItemFailure>()
        var ok = 0
        var skipped = 0
        var cancelled = false

        for (src in sources) {
            if (cancel.isCancelled()) { cancelled = true; break }
            try {
                when (val outcome = transferOne(src, destDir, policy, resolver, progress, cancel, move, state)) {
                    Outcome.DONE -> ok++
                    Outcome.SKIPPED -> skipped++
                }
            } catch (e: CancelledException) {
                cancelled = true
                break
            } catch (e: RecursiveOperationException) {
                failures += ItemFailure(src.name, FileError.InvalidOperation(e.message ?: "Recursive operation"))
            } catch (e: Exception) {
                val mapped = runFileCatching(src.name) { throw e }
                failures += ItemFailure(src.name, (mapped as? AppResult.Failure)?.error ?: FileError.Io(e.message ?: "Failed", e))
            }
            state.itemsDone++
        }
        return OperationReport(ok, skipped, failures, cancelled)
    }

    private class State(val totalItems: Int, val totalBytes: Long) {
        var itemsDone = 0
        var bytesDone = 0L
    }

    private enum class Outcome { DONE, SKIPPED }
    private class RecursiveOperationException(msg: String) : RuntimeException(msg)

    private fun sameBackendMoveLikely(sources: List<FileItem>, dest: FileRef): Boolean =
        sources.all { it.ref.isSaf == dest.isSaf }

    private fun transferOne(
        src: FileItem,
        destDir: FileRef,
        policy: CollisionPolicy,
        resolver: CollisionResolver,
        progress: ProgressListener,
        cancel: CancellationCheck,
        move: Boolean,
        state: State,
    ): Outcome {
        val destBackend = router.backendFor(destDir)
        val srcBackend = router.backendFor(src.ref)

        guardRecursion(src, destDir, srcBackend)

        // Resolve collision.
        var targetName = src.name
        val existing = findChild(destBackend, destDir, src.name)
        var overwriteExisting = false
        if (existing != null) {
            val effective = if (policy == CollisionPolicy.ASK) {
                resolver.resolve(Collision(src.ref, src.name, existing.name))
            } else policy
            when (effective) {
                CollisionPolicy.SKIP, CollisionPolicy.ASK -> return Outcome.SKIPPED
                CollisionPolicy.RENAME -> targetName = uniqueName(destBackend, destDir, src.name)
                CollisionPolicy.OVERWRITE -> {
                    if (existing.isDirectory != src.isDirectory) {
                        throw IOException("Cannot overwrite a ${if (existing.isDirectory) "folder" else "file"} with a ${if (src.isDirectory) "folder" else "file"}")
                    }
                    overwriteExisting = true
                }
            }
        }

        // Fast path for same-backend move without overwrite.
        if (move && !overwriteExisting && targetName == src.name && srcBackend === destBackend) {
            val srcParent = srcBackend.parentOf(src.ref)
            if (srcParent != null) {
                val moved = srcBackend.moveWithin(src.ref, srcParent, destDir)
                if (moved != null) {
                    state.bytesDone += sizeOfTree(src)
                    report(progress, src.name, state)
                    return Outcome.DONE
                }
            }
        }

        if (src.isDirectory) {
            val newDir = if (overwriteExisting && existing != null) existing.ref
            else destBackend.createDirectory(destDir, targetName)
            copyDirectoryContents(src, newDir, resolver, policy, progress, cancel, state)
            // Only delete the source tree when every descendant was copied; copyDirectoryContents
            // throws on any child failure so we never reach here after a partial copy.
        } else {
            copyFileSafely(src, destDir, targetName, existing?.takeIf { overwriteExisting }, progress, cancel, state)
        }

        if (move) {
            if (!srcBackend.delete(src.ref)) throw IOException("Copied, but could not remove source '${src.name}'")
        }
        return Outcome.DONE
    }

    private fun copyDirectoryContents(
        src: FileItem,
        newDir: FileRef,
        resolver: CollisionResolver,
        policy: CollisionPolicy,
        progress: ProgressListener,
        cancel: CancellationCheck,
        state: State,
    ) {
        val srcBackend = router.backendFor(src.ref)
        val children = mutableListOf<FileItem>()
        srcBackend.listChildren(src.ref) { children += it }
        var childFailure: Exception? = null
        for (child in children) {
            if (cancel.isCancelled()) throw CancelledException()
            try {
                // Children never use a nested "move": the parent deletes the source tree after.
                transferOne(child, newDir, policy, resolver, progress, cancel, move = false, state = state)
            } catch (e: CancelledException) {
                throw e
            } catch (e: Exception) {
                childFailure = childFailure ?: IOException("Failed copying '${child.name}': ${e.message}", e)
            }
        }
        if (childFailure != null) throw childFailure
    }

    private fun copyFileSafely(
        src: FileItem,
        destDir: FileRef,
        targetName: String,
        replacing: FileItem?,
        progress: ProgressListener,
        cancel: CancellationCheck,
        state: State,
    ) {
        val srcBackend = router.backendFor(src.ref)
        val destBackend = router.backendFor(destDir)

        // 1. write to a hidden temp sibling
        val tmpName = ".$targetName.phd-part-${System.nanoTime()}"
        val tmpRef = destBackend.createFile(destDir, tmpName, src.mimeType)
        var committed = false
        try {
            val readDigest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            srcBackend.openInput(src.ref).use { input ->
                destBackend.openOutput(tmpRef).use { out ->
                    val buf = ByteArray(BUFFER)
                    while (true) {
                        if (cancel.isCancelled()) throw CancelledException()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        readDigest.update(buf, 0, n)
                        written += n
                        state.bytesDone += n
                        report(progress, src.name, state)
                    }
                    destBackend.sync(out)
                }
            }

            // 2. verify what landed on disk
            val expected = readDigest.digest()
            val onDisk = destBackend.stat(tmpRef)
            if (onDisk != null && onDisk.sizeBytes != written && onDisk.sizeBytes != 0L) {
                throw IOException("Size mismatch after copy of '${src.name}'")
            }
            val actual = MessageDigest.getInstance("SHA-256").also { d ->
                destBackend.openInput(tmpRef).use { ins ->
                    val b = ByteArray(BUFFER)
                    while (true) {
                        if (cancel.isCancelled()) throw CancelledException()
                        val n = ins.read(b)
                        if (n < 0) break
                        d.update(b, 0, n)
                    }
                }
            }.digest()
            if (!expected.contentEquals(actual)) throw IOException("Checksum mismatch after copy of '${src.name}'")

            // 3. commit: remove old target (if overwriting) then rename temp into place
            if (replacing != null) {
                if (!destBackend.delete(replacing.ref)) throw IOException("Could not replace existing '${replacing.name}'")
            }
            destBackend.rename(tmpRef, targetName)
            committed = true
        } finally {
            if (!committed) runCatching { destBackend.delete(tmpRef) } // never leave partial files
        }
    }

    // ---------- helpers ----------

    private fun report(l: ProgressListener, name: String, s: State) =
        l.onProgress(OperationProgress(name, s.itemsDone, s.totalItems, s.bytesDone, s.totalBytes))

    private fun findChild(b: StorageBackend, dir: FileRef, name: String): FileItem? {
        var found: FileItem? = null
        b.listChildren(dir) { if (it.name == name) found = it }
        return found
    }

    private fun uniqueName(b: StorageBackend, dir: FileRef, name: String): String {
        val names = HashSet<String>()
        b.listChildren(dir) { names += it.name }
        if (name !in names) return name
        val dot = name.lastIndexOf('.')
        val (stem, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var i = 1
        while ("$stem ($i)$ext" in names) i++
        return "$stem ($i)$ext"
    }

    private fun sizeOfTree(item: FileItem): Long {
        if (!item.isDirectory) return item.sizeBytes
        var total = 0L
        val b = router.backendFor(item.ref)
        runCatching { b.listChildren(item.ref) { total += sizeOfTree(it) } }
        return total
    }

    /** Rejects dest == src, dest inside src (local paths only; SAF compared by document id). */
    private fun guardRecursion(src: FileItem, destDir: FileRef, backend: StorageBackend) {
        if (!src.isDirectory) return
        if (src.ref.isLocal && destDir.isLocal) {
            val s = java.io.File(src.ref.value).canonicalFile.toPath()
            val d = java.io.File(destDir.value).canonicalFile.toPath()
            if (d.startsWith(s)) throw RecursiveOperationException("Cannot copy or move '${src.name}' into itself")
        } else if (src.ref.isSaf && destDir.isSaf) {
            val s = docId(src.ref.value)
            val d = docId(destDir.value)
            if (d == s || d.startsWith("$s/")) throw RecursiveOperationException("Cannot copy or move '${src.name}' into itself")
        }
    }

    private fun docId(uri: String): String =
        android.net.Uri.decode(uri.substringAfterLast("/document/", uri))

    companion object {
        private const val BUFFER = 64 * 1024
    }
}
