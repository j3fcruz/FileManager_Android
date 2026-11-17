package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionPolicy
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Data-integrity and data-loss guarantees, proven with injected faults on the real engine. */
class IntegrityTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var fb: FaultyBackend
    private lateinit var ops: FileOperations
    private lateinit var src: File
    private lateinit var dst: File
    private val payload = ByteArray(400_000) { (it * 17).toByte() }

    @Before fun setUp() {
        fb = FaultyBackend()
        ops = FileOperations(object : BackendRouter { override fun backendFor(ref: FileRef): StorageBackend = fb })
        src = tmp.newFolder("s"); dst = tmp.newFolder("d")
    }

    private fun item(f: File) = LocalBackend().stat(f.ref())!!
    private fun copy(f: File) = ops.copy(listOf(item(f)), dst.ref(), CollisionPolicy.SKIP, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)
    private fun move(f: File) = ops.move(listOf(item(f)), dst.ref(), CollisionPolicy.SKIP, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)

    @Test fun `corrupted write is detected, reported as failure, and leaves no target or temp file`() {
        fb.corruptWrites = true
        val f = File(src, "a.bin").apply { writeBytes(payload) }
        val r = copy(f)
        assertEquals(0, r.succeeded); assertEquals(1, r.failures.size); assertFalse(r.isCompleteSuccess)
        assertEquals("nothing may remain in destination", 0, dst.list()!!.size)
        assertTrue(f.exists())
    }

    @Test fun `silently truncated write is detected`() {
        fb.truncateWrites = true
        val f = File(src, "a.bin").apply { writeBytes(payload) }
        val r = copy(f)
        assertEquals(1, r.failures.size); assertEquals(0, dst.list()!!.size)
    }

    @Test fun `corrupted overwrite does not destroy the existing destination file`() {
        File(dst, "a.bin").writeText("ORIGINAL")
        fb.corruptWrites = true
        val f = File(src, "a.bin").apply { writeBytes(payload) }
        val r = ops.copy(listOf(item(f)), dst.ref(), CollisionPolicy.OVERWRITE, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)
        assertEquals(1, r.failures.size)
        assertEquals("existing file must survive a failed overwrite", "ORIGINAL", File(dst, "a.bin").readText())
        assertEquals(listOf("a.bin"), dst.list()!!.toList())
    }

    @Test fun `cross-volume move (no atomic rename) copies verifies then deletes source`() {
        fb.noAtomicMove = true
        val f = File(src, "m.bin").apply { writeBytes(payload) }
        val r = move(f)
        assertTrue(r.isCompleteSuccess)
        assertFalse("source must be removed after a verified copy", f.exists())
        assertTrue(payload.contentEquals(File(dst, "m.bin").readBytes()))
    }

    @Test fun `move with corrupted copy never deletes the source`() {
        fb.noAtomicMove = true; fb.corruptWrites = true
        val f = File(src, "m.bin").apply { writeBytes(payload) }
        val r = move(f)
        assertEquals(1, r.failures.size)
        assertTrue("DATA LOSS: source deleted although copy failed verification", f.exists())
        assertTrue(payload.contentEquals(f.readBytes())); assertEquals(0, dst.list()!!.size)
    }

    @Test fun `move whose source cannot be removed reports failure not success`() {
        fb.noAtomicMove = true; fb.failDeleteNamed = "m.bin"
        val f = File(src, "m.bin").apply { writeBytes(payload) }
        val r = move(f)
        assertFalse(r.isCompleteSuccess); assertEquals(0, r.succeeded); assertEquals(1, r.failures.size)
    }

    @Test fun `directory move with one failing child keeps the source tree intact`() {
        fb.noAtomicMove = true
        val d = File(src, "dir").apply { mkdirs() }
        File(d, "ok.txt").writeText("ok"); File(d, "bad.bin").writeBytes(payload)
        fb.corruptWrites = true // every child write is corrupted -> all children fail verification
        val r = ops.move(listOf(item(d)), dst.ref(), CollisionPolicy.RENAME, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)
        assertEquals(1, r.failures.size); assertEquals(0, r.succeeded)
        assertTrue("source tree must survive", File(d, "ok.txt").exists() && File(d, "bad.bin").exists())
    }

    @Test fun `no temp files remain after any failure mode`() {
        for (mode in 0..1) {
            fb.corruptWrites = mode == 0; fb.truncateWrites = mode == 1
            copy(File(src, "x$mode").apply { writeBytes(payload) })
        }
        assertFalse(dst.list()!!.any { it.contains("phd-part") })
    }
}
