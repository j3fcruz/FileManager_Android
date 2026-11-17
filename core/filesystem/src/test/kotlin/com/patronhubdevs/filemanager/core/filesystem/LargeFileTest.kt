package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipEngine
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipLimits
import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionPolicy
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Run with a small heap (-Xmx128m in the harness): passing proves the engines stream, not buffer. */
class LargeFileTest {
    @get:Rule val tmp = TemporaryFolder()
    private val size = 256L * 1024 * 1024

    private fun makeBig(f: File) {
        // Pseudo-random head/middle/tail so a truncated or shifted copy cannot match by accident.
        RandomAccessFile(f, "rw").use { r ->
            r.setLength(size)
            val rnd = java.util.Random(42); val b = ByteArray(1 shl 20)
            listOf(0L, size / 2, size - b.size).forEach { pos -> rnd.nextBytes(b); r.seek(pos); r.write(b) }
        }
    }

    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").also { d -> f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } } }.digest().toList()

    @Test fun `256 MiB copy is exact, reports progress, and uses bounded memory`() {
        val src = tmp.newFolder("s"); val dst = tmp.newFolder("d")
        val big = File(src, "big.bin").also(::makeBig)
        var lastBytes = 0L; var calls = 0
        val r = FileOperations(LocalRouter()).copy(listOf(big.item()), dst.ref(), CollisionPolicy.SKIP, FAIL_ON_ASK,
            { p -> calls++; lastBytes = p.bytesDone }, NEVER_CANCEL)
        assertTrue(r.isCompleteSuccess)
        assertEquals(size, File(dst, "big.bin").length()); assertEquals(sha(big), sha(File(dst, "big.bin")))
        assertEquals(size, lastBytes); assertTrue(calls > 100)
    }

    @Test fun `256 MiB zip create and extract round trip`() {
        val src = tmp.newFolder("zs"); val work = tmp.newFolder("zw"); val out = tmp.newFolder("zo")
        val big = File(src, "big.bin").also(::makeBig)
        val engine = ZipEngine(LocalRouter(), ZipLimits(ratioFloorBytes = Long.MAX_VALUE)) // mostly-zero file compresses extremely well
        val made = engine.create(listOf(big.item()), work.ref(), "big.zip", NO_PROGRESS, NEVER_CANCEL)
        assertTrue("got $made", made is AppResult.Success)
        val r = engine.extract((made as AppResult.Success).value, out.ref(), null, NO_PROGRESS, NEVER_CANCEL)
        assertEquals(null, r.error)
        assertEquals(sha(big), sha(File(out, "big.bin")))
    }

    @Test fun `all-zero 256 MiB entry (about 1000 to 1 bomb) is refused under default limits with no partial file`() {
        val src = tmp.newFolder("bs"); val work = tmp.newFolder("bw"); val out = tmp.newFolder("bo")
        val zeros = File(src, "zeros.bin").also { RandomAccessFile(it, "rw").use { r -> r.setLength(size) } }
        val zip = (ZipEngine(LocalRouter(), ZipLimits(ratioFloorBytes = Long.MAX_VALUE))
            .create(listOf(zeros.item()), work.ref(), "z.zip", NO_PROGRESS, NEVER_CANCEL) as AppResult.Success).value
        val r = ZipEngine(LocalRouter()).extract(zip, out.ref(), null, NO_PROGRESS, NEVER_CANCEL)
        assertTrue("default limits must flag a bomb, got ${r.error}", r.error is com.patronhubdevs.filemanager.core.common.FileError.UnsafeArchive)
        assertEquals("no partial file may remain", 0, out.list()!!.size)
        assertTrue("must stop early, not after writing the whole entry", r.extractedBytes < size)
    }
}
