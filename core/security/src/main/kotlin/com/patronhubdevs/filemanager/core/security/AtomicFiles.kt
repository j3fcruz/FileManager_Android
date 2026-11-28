package com.patronhubdevs.filemanager.core.security

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Replaces [target] with [tmp] (written next to it), atomically where the file system supports it.
 *
 * `File.renameTo` is not suitable for overwriting: on Windows it returns false when the target already exists
 * (it only worked on Linux/Android by accident of POSIX rename semantics). `Files.move` with REPLACE_EXISTING has
 * defined behaviour everywhere, and is available from API 26 (this app's minSdk).
 * On failure the temporary file is removed and the exception propagates; the previous [target] is left intact.
 */
internal object AtomicFiles {
    fun replace(tmp: File, target: File) {
        try {
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }
}
