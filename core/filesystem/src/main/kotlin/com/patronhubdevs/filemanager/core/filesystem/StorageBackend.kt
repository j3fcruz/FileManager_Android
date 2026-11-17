package com.patronhubdevs.filemanager.core.filesystem

import java.io.InputStream
import java.io.OutputStream

/**
 * Blocking storage primitives. Every call may do disk IO: callers MUST invoke from an IO
 * dispatcher, never the main thread. Implementations throw standard exceptions
 * (FileNotFoundException, SecurityException, java.nio.file.FileAlreadyExistsException, IOException)
 * which `runFileCatching` maps to typed FileError values.
 */
interface StorageBackend {

    /** Streams children to [consumer] so large directories are never fully materialized here. */
    fun listChildren(dir: FileRef, consumer: (FileItem) -> Unit)

    /** Returns null when the target does not exist. */
    fun stat(ref: FileRef): FileItem?

    fun openInput(ref: FileRef): InputStream

    /** Opens for writing, truncating existing content. */
    fun openOutput(ref: FileRef): OutputStream

    /** Flush to stable storage where the backend can (local fsync). Default no-op. */
    fun sync(out: OutputStream) {}

    fun createDirectory(parent: FileRef, name: String): FileRef

    fun createFile(parent: FileRef, name: String, mimeType: String?): FileRef

    /** Recursive. Must never follow symlinks out of the tree. Returns false if anything remained. */
    fun delete(ref: FileRef): Boolean

    /** Rename within the same parent. Must fail rather than overwrite an existing sibling. */
    fun rename(ref: FileRef, newName: String): FileRef

    /**
     * Server/OS-side move to another directory of the same backend when cheap and atomic.
     * Returns the new ref, or null if the caller should fall back to copy + delete.
     */
    fun moveWithin(source: FileRef, sourceParent: FileRef, targetParent: FileRef): FileRef?

    fun parentOf(ref: FileRef): FileRef?

    /** Free bytes at/under [ref], or -1 when unknown (e.g. some SAF providers). */
    fun availableBytes(ref: FileRef): Long
}

/** Picks the backend for a ref. */
interface BackendRouter {
    fun backendFor(ref: FileRef): StorageBackend
}
