package com.patronhubdevs.filemanager.core.filesystem

import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/** Direct-path backend for locations the app may legitimately open (app-private dirs, etc.). */
class LocalBackend : StorageBackend {

    private fun file(ref: FileRef) = File(ref.value)

    private fun toItem(f: File): FileItem {
        val isDir = f.isDirectory
        return FileItem(
            ref = FileRef.local(f.absolutePath),
            name = f.name,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else f.length(),
            lastModified = f.lastModified(),
            mimeType = if (isDir) null else MimeCategories.mimeFor(f.extension),
            canRead = f.canRead(),
            canWrite = f.canWrite(),
        )
    }

    override fun listChildren(dir: FileRef, consumer: (FileItem) -> Unit) {
        val d = file(dir)
        if (!d.exists()) throw FileNotFoundException(dir.value)
        if (!d.isDirectory) throw IOException("Not a directory: ${dir.value}")
        // DirectoryStream is lazy and surfaces AccessDeniedException instead of a silent null
        // (File.listFiles returns null on failure, which hides the reason).
        Files.newDirectoryStream(d.toPath()).use { stream ->
            for (p in stream) consumer(toItem(p.toFile()))
        }
    }

    override fun stat(ref: FileRef): FileItem? {
        val f = file(ref)
        return if (Files.exists(f.toPath(), LinkOption.NOFOLLOW_LINKS) || f.exists()) toItem(f) else null
    }

    override fun openInput(ref: FileRef): InputStream = FileInputStream(file(ref))

    override fun openOutput(ref: FileRef): OutputStream = FileOutputStream(file(ref))

    override fun sync(out: OutputStream) {
        (out as? FileOutputStream)?.apply {
            flush()
            fd.sync()
        }
    }

    override fun createDirectory(parent: FileRef, name: String): FileRef {
        requireSafeName(name)
        val target = File(file(parent), name)
        // Files.createDirectory fails if the target exists, which is what we want (no silent reuse).
        Files.createDirectory(target.toPath())
        return FileRef.local(target.absolutePath)
    }

    override fun createFile(parent: FileRef, name: String, mimeType: String?): FileRef {
        requireSafeName(name)
        val target = File(file(parent), name)
        Files.createFile(target.toPath())
        return FileRef.local(target.absolutePath)
    }

    override fun delete(ref: FileRef): Boolean = deleteTree(file(ref))

    private fun deleteTree(f: File): Boolean {
        val path = f.toPath()
        // Symlinks are removed as links, never traversed.
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            Files.newDirectoryStream(path).use { ds ->
                for (child in ds) deleteTree(child.toFile())
            }
        }
        return try {
            Files.deleteIfExists(path)
            !Files.exists(path, LinkOption.NOFOLLOW_LINKS)
        } catch (e: java.nio.file.DirectoryNotEmptyException) {
            false
        }
    }

    override fun rename(ref: FileRef, newName: String): FileRef {
        requireSafeName(newName)
        val src = file(ref)
        val dst = File(src.parentFile, newName)
        if (!Files.exists(src.toPath(), LinkOption.NOFOLLOW_LINKS)) throw FileNotFoundException(ref.value)
        // No REPLACE_EXISTING: throws FileAlreadyExistsException on collision.
        Files.move(src.toPath(), dst.toPath())
        return FileRef.local(dst.absolutePath)
    }

    override fun moveWithin(source: FileRef, sourceParent: FileRef, targetParent: FileRef): FileRef? {
        val src = file(source)
        val dst = File(file(targetParent), src.name)
        return try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.ATOMIC_MOVE)
            FileRef.local(dst.absolutePath)
        } catch (e: FileAlreadyExistsException) {
            throw e
        } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
            null // different filesystem/volume: caller falls back to copy + verify + delete
        } catch (e: java.nio.file.FileSystemException) {
            // Cross-device rename surfaces as a generic FileSystemException on some devices.
            if (e.reason?.contains("cross-device", ignoreCase = true) == true ||
                e.message?.contains("EXDEV") == true
            ) null else throw e
        }
    }

    override fun parentOf(ref: FileRef): FileRef? = file(ref).parentFile?.let { FileRef.local(it.absolutePath) }

    override fun availableBytes(ref: FileRef): Long {
        var f: File? = file(ref)
        while (f != null && !f.exists()) f = f.parentFile
        return f?.usableSpace ?: -1L
    }

    companion object {
        /** Rejects names that could escape their parent directory. */
        fun requireSafeName(name: String) {
            require(name.isNotBlank()) { "Name is empty" }
            require(name != "." && name != "..") { "Invalid name" }
            require('/' !in name && '\u0000' !in name) { "Name contains illegal characters" }
        }
    }
}
