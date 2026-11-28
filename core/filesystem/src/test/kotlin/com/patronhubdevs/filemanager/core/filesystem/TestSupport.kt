package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.filesystem.ops.CancellationCheck
import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionPolicy
import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionResolver
import com.patronhubdevs.filemanager.core.filesystem.ops.ProgressListener
import java.io.File

/** Routes everything to LocalBackend so engines can be tested on the plain JVM. */
class LocalRouter(val backend: LocalBackend = LocalBackend()) : BackendRouter {
    override fun backendFor(ref: FileRef): StorageBackend = backend
}

fun File.ref() = FileRef.local(absolutePath)

fun File.item(): FileItem = LocalBackend().stat(ref())!!

val NEVER_CANCEL = CancellationCheck { false }
val NO_PROGRESS = ProgressListener { }
val FAIL_ON_ASK = CollisionResolver { error("resolver must not be called for this policy") }
val RENAME_ALL = CollisionResolver { CollisionPolicy.RENAME }

/** Fault-injecting wrapper around the real LocalBackend, for integrity / data-loss tests. */
class FaultyBackend(
    private val d: LocalBackend = LocalBackend(),
    @Volatile var corruptWrites: Boolean = false,
    @Volatile var truncateWrites: Boolean = false,
    @Volatile var noAtomicMove: Boolean = false,
    @Volatile var failDeleteNamed: String? = null,
) : StorageBackend by d {

    override fun openOutput(ref: FileRef): java.io.OutputStream {
        val real = d.openOutput(ref)
        if (!corruptWrites && !truncateWrites) return real
        return object : java.io.OutputStream() {
            var first = true; var written = 0L
            override fun write(b: Int) = real.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (truncateWrites) { if (written > 0) return }       // silently drop everything after the first buffer
                val copy = b.copyOfRange(off, off + len)
                if (corruptWrites && first && len > 0) { copy[0] = (copy[0].toInt() xor 0x55).toByte(); first = false }
                real.write(copy, 0, copy.size); written += len
            }
            override fun flush() = real.flush()
            override fun close() = real.close()
        }
    }

    override fun moveWithin(source: FileRef, sourceParent: FileRef, targetParent: FileRef): FileRef? =
        if (noAtomicMove) null else d.moveWithin(source, sourceParent, targetParent)

    override fun delete(ref: FileRef): Boolean =
        if (failDeleteNamed != null && ref.value.replace('\\', '/').endsWith("/" + failDeleteNamed)) false else d.delete(ref)

    // The wrapper breaks FileOutputStream identity, so fsync is skipped here (covered by real-backend tests).
    override fun sync(out: java.io.OutputStream) {}
}
