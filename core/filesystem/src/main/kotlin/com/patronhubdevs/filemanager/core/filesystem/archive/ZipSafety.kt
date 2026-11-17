package com.patronhubdevs.filemanager.core.filesystem.archive

import com.patronhubdevs.filemanager.core.common.FileError

/** Limits that bound the damage a hostile archive can do. Counted on ACTUAL bytes, not headers. */
data class ZipLimits(
    val maxEntries: Int = 20_000,
    val maxTotalBytes: Long = 4L * 1024 * 1024 * 1024,
    val maxEntryBytes: Long = 2L * 1024 * 1024 * 1024,
    /** Per-entry expansion ratio considered a bomb once the entry exceeds [ratioFloorBytes]. */
    val maxRatio: Long = 200,
    val ratioFloorBytes: Long = 8L * 1024 * 1024,
    val maxPathDepth: Int = 64,
    val maxNameLength: Int = 255,
)

class UnsafeArchiveException(val reason: String) : RuntimeException(reason) {
    fun toError() = FileError.UnsafeArchive(reason)
}

object ZipSafety {

    /**
     * Validates and normalizes an entry name into safe path segments.
     * Throws [UnsafeArchiveException] for anything that could escape the destination:
     * absolute paths, "..", backslash tricks, drive letters, NULs, over-deep or over-long names.
     */
    fun safeSegments(rawName: String, limits: ZipLimits = ZipLimits()): List<String> {
        if (rawName.isEmpty()) throw UnsafeArchiveException("Empty entry name")
        if ('\u0000' in rawName) throw UnsafeArchiveException("NUL byte in entry name")
        // Treat both separators as separators: a Windows-style "..\\evil" must not slip through.
        val unified = rawName.replace('\\', '/')
        if (unified.startsWith("/")) throw UnsafeArchiveException("Absolute path in entry: $rawName")
        if (Regex("^[A-Za-z]:").containsMatchIn(unified)) throw UnsafeArchiveException("Drive path in entry: $rawName")

        val segments = unified.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty()) throw UnsafeArchiveException("Entry has no usable name: $rawName")
        if (segments.any { it == ".." }) throw UnsafeArchiveException("Path traversal in entry: $rawName")
        if (segments.size > limits.maxPathDepth) throw UnsafeArchiveException("Entry path too deep: $rawName")
        if (segments.any { it.length > limits.maxNameLength }) throw UnsafeArchiveException("Entry name too long")
        return segments
    }

    /** Defense in depth for local destinations: resolved path must stay under the root. */
    fun assertInside(rootCanonical: java.io.File, target: java.io.File) {
        val root = rootCanonical.canonicalFile.toPath()
        val resolved = target.canonicalFile.toPath()
        if (!resolved.startsWith(root)) throw UnsafeArchiveException("Resolved path escapes destination")
    }
}
