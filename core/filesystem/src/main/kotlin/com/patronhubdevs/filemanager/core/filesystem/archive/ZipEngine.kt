package com.patronhubdevs.filemanager.core.filesystem.archive

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.filesystem.BackendRouter
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.StorageBackend
import com.patronhubdevs.filemanager.core.filesystem.ops.CancellationCheck
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import com.patronhubdevs.filemanager.core.filesystem.ops.OperationProgress
import com.patronhubdevs.filemanager.core.filesystem.ops.ProgressListener
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipEntryInfo(
    val name: String,
    val isDirectory: Boolean,
    val compressedSize: Long, // -1 when unknown (streamed entries)
    val size: Long,           // -1 when unknown
    val lastModified: Long,
)

data class ExtractReport(
    val extractedFiles: Int,
    val extractedBytes: Long,
    val error: FileError?,
    val cancelled: Boolean,
)

/**
 * Streaming ZIP engine over [StorageBackend] streams (works for local and SAF alike).
 * Password-protected (encrypted) ZIPs are NOT supported: java.util.zip cannot decrypt, and a
 * weak ZipCrypto implementation would give a false sense of security. They are detected and
 * rejected with a clear error instead.
 */
class ZipEngine(
    private val router: BackendRouter,
    private val limits: ZipLimits = ZipLimits(),
) {

    /** Lists entries without extracting. Bounded by [ZipLimits.maxEntries]. */
    fun list(archive: FileRef): AppResult<List<ZipEntryInfo>> = try {
        val out = ArrayList<ZipEntryInfo>()
        router.backendFor(archive).openInput(archive).use { raw ->
            ZipInputStream(raw).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    if (out.size >= limits.maxEntries) throw UnsafeArchiveException("Too many entries")
                    ZipSafety.safeSegments(e.name, limits) // flag malicious names at list time too
                    out += ZipEntryInfo(e.name, e.isDirectory, e.compressedSize, e.size, e.time)
                    zin.closeEntry()
                }
            }
        }
        if (out.isEmpty()) AppResult.Failure(FileError.InvalidArchive("Archive is empty or not a ZIP file"))
        else AppResult.Success(out)
    } catch (e: UnsafeArchiveException) {
        AppResult.Failure(e.toError())
    } catch (e: ZipException) {
        AppResult.Failure(FileError.InvalidArchive(e.message ?: "Malformed ZIP", e))
    } catch (e: IOException) {
        AppResult.Failure(FileError.Io(e.message ?: "Read error", e))
    }

    /**
     * Extracts into [destDir]. [only] = exact entry names for selective extraction (null = all).
     * Aborts on the first unsafe entry and removes nothing already written by earlier safe
     * entries (they were valid), but the report carries the error so the UI never shows success.
     */
    fun extract(
        archive: FileRef,
        destDir: FileRef,
        only: Set<String>? = null,
        progress: ProgressListener,
        cancel: CancellationCheck,
    ): ExtractReport {
        val dest = router.backendFor(destDir)
        var files = 0
        var total = 0L
        var entries = 0
        val dirCache = HashMap<String, FileRef>() // "a/b" -> ref, avoids repeated lookups
        dirCache[""] = destDir

        return try {
            router.backendFor(archive).openInput(archive).use { rawIn ->
                val raw = CountingInputStream(rawIn)
                ZipInputStream(raw).use { zin ->
                    while (true) {
                        if (cancel.isCancelled()) return ExtractReport(files, total, null, true)
                        val e = zin.nextEntry ?: break
                        if (++entries > limits.maxEntries) throw UnsafeArchiveException("Too many entries")
                        val segments = ZipSafety.safeSegments(e.name, limits)
                        if (only != null && e.name !in only) { zin.closeEntry(); continue }

                        if (e.isDirectory) {
                            ensureDir(dest, destDir, segments, dirCache)
                            zin.closeEntry()
                            continue
                        }

                        val parent = ensureDir(dest, destDir, segments.dropLast(1), dirCache)
                        val fileName = segments.last()
                        // Never overwrite silently: unique name instead.
                        val finalName = uniqueChildName(dest, parent, fileName)
                        val written = writeEntry(zin, raw, dest, parent, finalName, e, total, progress, cancel)
                        total += written
                        files++
                        zin.closeEntry()
                    }
                }
            }
            ExtractReport(files, total, null, false)
        } catch (e: UnsafeArchiveException) {
            ExtractReport(files, total, e.toError(), false)
        } catch (e: FileOperations.CancelledException) {
            ExtractReport(files, total, null, true)
        } catch (e: ZipException) {
            ExtractReport(files, total, FileError.InvalidArchive(e.message ?: "Malformed ZIP", e), false)
        } catch (e: IOException) {
            val msg = e.message.orEmpty()
            val err = if (msg.contains("ENOSPC") || msg.contains("No space", true))
                FileError.InsufficientSpace(-1, 0) else FileError.Io(msg.ifBlank { "IO error" }, e)
            ExtractReport(files, total, err, false)
        }
    }

    private fun writeEntry(
        zin: ZipInputStream,
        counter: CountingInputStream,
        dest: StorageBackend,
        parent: FileRef,
        name: String,
        entry: ZipEntry,
        totalSoFar: Long,
        progress: ProgressListener,
        cancel: CancellationCheck,
    ): Long {
        val target = dest.createFile(parent, name, null)
        var ok = false
        var written = 0L
        try {
            dest.openOutput(target).use { out ->
                written = copyBounded(zin, counter, out, totalSoFar, name, progress, cancel)
                dest.sync(out)
            }
            ok = true
        } finally {
            if (!ok) runCatching { dest.delete(target) } // no partial files on failure/cancel/bomb
        }
        return written
    }

    private fun copyBounded(
        input: InputStream,
        counter: CountingInputStream,
        out: OutputStream,
        totalSoFar: Long,
        name: String,
        progress: ProgressListener,
        cancel: CancellationCheck,
    ): Long {
        val buf = ByteArray(64 * 1024)
        var entryBytes = 0L
        val compressedStart = counter.count
        while (true) {
            if (cancel.isCancelled()) throw FileOperations.CancelledException()
            val n = input.read(buf)
            if (n < 0) break
            entryBytes += n
            if (entryBytes > limits.maxEntryBytes) throw UnsafeArchiveException("Entry '$name' exceeds size limit")
            if (totalSoFar + entryBytes > limits.maxTotalBytes) throw UnsafeArchiveException("Total extracted size exceeds limit")
            // Header sizes are attacker-controlled and absent for streamed entries, so measure the
            // compressed bytes actually consumed from the source instead.
            val consumed = (counter.count - compressedStart).coerceAtLeast(1L)
            if (entryBytes > limits.ratioFloorBytes && entryBytes / consumed > limits.maxRatio) {
                throw UnsafeArchiveException("Suspicious compression ratio in '$name' (possible decompression bomb)")
            }
            out.write(buf, 0, n)
            progress.onProgress(OperationProgress(name, 0, 0, totalSoFar + entryBytes, -1))
        }
        return entryBytes
    }

    private fun ensureDir(
        dest: StorageBackend,
        root: FileRef,
        segments: List<String>,
        cache: HashMap<String, FileRef>,
    ): FileRef {
        var current = root
        var key = ""
        for (seg in segments) {
            key = if (key.isEmpty()) seg else "$key/$seg"
            current = cache.getOrPut(key) {
                var found: FileItem? = null
                dest.listChildren(current) { if (it.name == seg) found = it }
                val f = found
                when {
                    f == null -> dest.createDirectory(current, seg)
                    f.isDirectory -> f.ref
                    else -> throw UnsafeArchiveException("Entry path conflicts with existing file: $key")
                }
            }
        }
        return current
    }

    private fun uniqueChildName(dest: StorageBackend, dir: FileRef, name: String): String {
        val names = HashSet<String>()
        dest.listChildren(dir) { names += it.name }
        if (name !in names) return name
        val dot = name.lastIndexOf('.')
        val (stem, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var i = 1
        while ("$stem ($i)$ext" in names) i++
        return "$stem ($i)$ext"
    }

    // ------------------------------------------------------------------ create

    /**
     * Creates a ZIP from [sources] at [destDir]/[zipName]. Written to a temp file and renamed so an
     * interrupted run leaves no corrupt archive. Does not follow into the output file itself.
     */
    fun create(
        sources: List<FileItem>,
        destDir: FileRef,
        zipName: String,
        progress: ProgressListener,
        cancel: CancellationCheck,
    ): AppResult<FileRef> {
        val dest = router.backendFor(destDir)
        val tmpName = ".$zipName.phd-part-${System.nanoTime()}"
        var tmp: FileRef? = null
        var committed = false
        return try {
            val finalName = uniqueChildName(dest, destDir, zipName)
            tmp = dest.createFile(destDir, tmpName, "application/zip")
            var bytes = 0L
            dest.openOutput(tmp).use { raw ->
                ZipOutputStream(raw.buffered()).use { zout ->
                    val usedNames = HashSet<String>()
                    val outputRef = checkNotNull(tmp)
                    for (s in sources) addTree(s, s.name, zout, usedNames, cancel, outputRef) { n ->
                        bytes += n
                        progress.onProgress(OperationProgress(s.name, 0, 0, bytes, -1))
                    }
                    zout.finish()
                    zout.flush()
                    // fsync BEFORE the stream chain is closed; syncing a closed stream throws.
                    dest.sync(raw)
                }
            }
            val ref = dest.rename(tmp, finalName)
            committed = true
            AppResult.Success(ref)
        } catch (e: FileOperations.CancelledException) {
            AppResult.Failure(FileError.Cancelled)
        } catch (e: IOException) {
            AppResult.Failure(FileError.Io(e.message ?: "ZIP creation failed", e))
        } catch (e: SecurityException) {
            AppResult.Failure(FileError.PermissionDenied(zipName, e))
        } finally {
            if (!committed && tmp != null) runCatching { dest.delete(tmp) }
        }
    }

    private fun addTree(
        item: FileItem,
        entryPath: String,
        zout: ZipOutputStream,
        used: HashSet<String>,
        cancel: CancellationCheck,
        exclude: FileRef,
        onBytes: (Long) -> Unit,
    ) {
        if (cancel.isCancelled()) throw FileOperations.CancelledException()
        // The temp output may live inside the tree being archived; never archive it into itself.
        if (item.ref == exclude) return
        val backend = router.backendFor(item.ref)
        if (item.isDirectory) {
            val dirName = "$entryPath/"
            if (used.add(dirName)) {
                zout.putNextEntry(ZipEntry(dirName).apply { time = item.lastModified })
                zout.closeEntry()
            }
            val kids = ArrayList<FileItem>()
            backend.listChildren(item.ref) { kids += it }
            for (k in kids) addTree(k, "$entryPath/${k.name}", zout, used, cancel, exclude, onBytes)
        } else {
            if (!used.add(entryPath)) return
            zout.putNextEntry(ZipEntry(entryPath).apply { time = item.lastModified })
            backend.openInput(item.ref).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    if (cancel.isCancelled()) throw FileOperations.CancelledException()
                    val n = input.read(buf)
                    if (n < 0) break
                    zout.write(buf, 0, n)
                    onBytes(n.toLong())
                }
            }
            zout.closeEntry()
        }
    }
}

/** Counts bytes pulled from the underlying (compressed) stream. */
internal class CountingInputStream(private val delegate: InputStream) : InputStream() {
    var count: Long = 0
        private set
    override fun read(): Int = delegate.read().also { if (it >= 0) count++ }
    override fun read(b: ByteArray, off: Int, len: Int): Int =
        delegate.read(b, off, len).also { if (it > 0) count += it }
    override fun available(): Int = delegate.available()
    override fun close() = delegate.close()
}
