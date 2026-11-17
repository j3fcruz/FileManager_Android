package com.patronhubdevs.filemanager.core.common

import kotlinx.coroutines.CancellationException

/** Typed failure causes shared across modules. Never swallow these as success. */
sealed class FileError(open val message: String, open val cause: Throwable? = null) {
    data class NotFound(val path: String) : FileError("Not found: $path")
    data class PermissionDenied(val path: String, override val cause: Throwable? = null) :
        FileError("Permission denied: $path", cause)
    data class AlreadyExists(val path: String) : FileError("Already exists: $path")
    data class InsufficientSpace(val required: Long, val available: Long) :
        FileError("Insufficient storage: need $required bytes, have $available")
    data class InvalidOperation(val reason: String) : FileError(reason)
    data class UnsafeArchive(val reason: String) : FileError("Unsafe archive: $reason")
    data class InvalidArchive(val reason: String, override val cause: Throwable? = null) :
        FileError("Invalid archive: $reason", cause)
    data class Io(override val message: String, override val cause: Throwable? = null) :
        FileError(message, cause)
    data object Cancelled : FileError("Operation cancelled")
}

sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: FileError) : AppResult<Nothing>
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(value))
    is AppResult.Failure -> this
}

inline fun <T> AppResult<T>.onFailure(block: (FileError) -> Unit): AppResult<T> {
    if (this is AppResult.Failure) block(error)
    return this
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Success)?.value

/**
 * Runs [block], mapping well-known exceptions to [FileError]. CancellationException is rethrown
 * so structured concurrency keeps working.
 */
inline fun <T> runFileCatching(path: String = "", block: () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: SecurityException) {
    AppResult.Failure(FileError.PermissionDenied(path, e))
} catch (e: java.io.FileNotFoundException) {
    AppResult.Failure(FileError.NotFound(path))
} catch (e: java.nio.file.NoSuchFileException) {
    AppResult.Failure(FileError.NotFound(path))
} catch (e: java.nio.file.FileAlreadyExistsException) {
    AppResult.Failure(FileError.AlreadyExists(path))
} catch (e: java.nio.file.AccessDeniedException) {
    AppResult.Failure(FileError.PermissionDenied(path, e))
} catch (e: UnsupportedOperationException) {
    AppResult.Failure(FileError.InvalidOperation(e.message ?: "Operation not supported here"))
} catch (e: IllegalArgumentException) {
    AppResult.Failure(FileError.InvalidOperation(e.message ?: "Invalid argument"))
} catch (e: java.io.IOException) {
    val msg = e.message.orEmpty()
    if (msg.contains("ENOSPC") || msg.contains("No space left", ignoreCase = true)) {
        AppResult.Failure(FileError.InsufficientSpace(required = -1, available = 0))
    } else {
        AppResult.Failure(FileError.Io(msg.ifBlank { e.javaClass.simpleName }, e))
    }
}
