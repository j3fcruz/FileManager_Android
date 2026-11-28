package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.filesystem.ops.CancellationCheck
import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionPolicy
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class FileOperationsTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var ops: FileOperations
    private lateinit var src: File
    private lateinit var dst: File

    @Before fun setUp() {
        ops = FileOperations(LocalRouter())
        src = tmp.newFolder("src"); dst = tmp.newFolder("dst")
    }

    private fun copy(items: List<File>, policy: CollisionPolicy, cancel: CancellationCheck = NEVER_CANCEL, resolver: com.patronhubdevs.filemanager.core.filesystem.ops.CollisionResolver = FAIL_ON_ASK) =
        ops.copy(items.map { it.item() }, dst.ref(), policy, resolver, NO_PROGRESS, cancel)

    @Test fun `copy preserves content and leaves no temp files`() {
        val f = File(src, "a.bin").apply { writeBytes(ByteArray(300_000) { (it % 251).toByte() }) }
        val r = copy(listOf(f), CollisionPolicy.SKIP)
        assertTrue(r.isCompleteSuccess)
        assertArrayEquals(f.readBytes(), File(dst, "a.bin").readBytes())
        assertEquals(listOf("a.bin"), dst.list()!!.toList())
        assertTrue(f.exists())
    }

    @Test fun `copy directory recursively`() {
        val d = File(src, "d").apply { mkdirs() }
        File(d, "x.txt").writeText("x"); File(d, "sub").mkdirs(); File(d, "sub/y.txt").writeText("y")
        assertTrue(copy(listOf(d), CollisionPolicy.SKIP).isCompleteSuccess)
        assertEquals("y", File(dst, "d/sub/y.txt").readText())
    }

    @Test fun `collision SKIP keeps destination untouched and reports skipped`() {
        File(dst, "a.txt").writeText("old")
        val f = File(src, "a.txt").apply { writeText("new") }
        val r = copy(listOf(f), CollisionPolicy.SKIP)
        assertEquals(1, r.skipped); assertEquals(0, r.succeeded)
        assertEquals("old", File(dst, "a.txt").readText())
    }

    @Test fun `collision OVERWRITE replaces content`() {
        File(dst, "a.txt").writeText("old")
        val f = File(src, "a.txt").apply { writeText("new") }
        assertTrue(copy(listOf(f), CollisionPolicy.OVERWRITE).isCompleteSuccess)
        assertEquals("new", File(dst, "a.txt").readText())
    }

    @Test fun `collision RENAME keeps both with numbered name`() {
        File(dst, "a.txt").writeText("old")
        val f = File(src, "a.txt").apply { writeText("new") }
        assertTrue(copy(listOf(f), CollisionPolicy.RENAME).isCompleteSuccess)
        assertEquals("old", File(dst, "a.txt").readText())
        assertEquals("new", File(dst, "a (1).txt").readText())
    }

    @Test fun `ASK policy delegates to resolver`() {
        File(dst, "a.txt").writeText("old")
        val f = File(src, "a.txt").apply { writeText("new") }
        val asked = AtomicInteger()
        val r = copy(listOf(f), CollisionPolicy.ASK, resolver = { asked.incrementAndGet(); CollisionPolicy.OVERWRITE })
        assertEquals(1, asked.get()); assertTrue(r.isCompleteSuccess)
        assertEquals("new", File(dst, "a.txt").readText())
    }

    @Test fun `move removes source only after successful copy`() {
        val f = File(src, "m.txt").apply { writeText("data") }
        assertTrue(ops.move(listOf(f.item()), dst.ref(), CollisionPolicy.SKIP, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL).isCompleteSuccess)
        assertFalse(f.exists()); assertEquals("data", File(dst, "m.txt").readText())
    }

    @Test fun `move with skipped collision does not delete source`() {
        File(dst, "m.txt").writeText("keep")
        val f = File(src, "m.txt").apply { writeText("data") }
        val r = ops.move(listOf(f.item()), dst.ref(), CollisionPolicy.SKIP, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)
        assertEquals(1, r.skipped)
        assertTrue("source must survive a skipped move", f.exists())
    }

    @Test fun `copying a folder into itself is rejected`() {
        val d = File(src, "d").apply { mkdirs() }; File(d, "f").writeText("1")
        val inner = File(d, "inner").apply { mkdirs() }
        val r = ops.copy(listOf(d.item()), inner.ref(), CollisionPolicy.RENAME, RENAME_ALL, NO_PROGRESS, NEVER_CANCEL)
        assertEquals(0, r.succeeded); assertEquals(1, r.failures.size)
        assertTrue(r.failures[0].error is FileError.InvalidOperation)
        assertFalse(File(inner, "d").exists())
    }

    @Test fun `missing destination is reported as failure for every item`() {
        val f = File(src, "a").apply { writeText("1") }
        val r = ops.copy(listOf(f.item()), File(tmp.root, "nope").ref(), CollisionPolicy.SKIP, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)
        assertEquals(1, r.failures.size); assertEquals(0, r.succeeded)
    }

    @Test fun `partial failure is reported honestly`() {
        val good = File(src, "good.txt").apply { writeText("ok") }
        val gone = File(src, "gone.txt").apply { writeText("x") }
        val items = listOf(good.item(), gone.item())
        gone.delete() // vanishes between listing and operation
        val r = ops.copy(items, dst.ref(), CollisionPolicy.SKIP, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)
        assertEquals(1, r.succeeded); assertEquals(1, r.failures.size)
        assertFalse(r.isCompleteSuccess); assertTrue(r.isPartial)
    }

    @Test fun `cancellation stops mid-file and leaves no partial output`() {
        val big = File(src, "big.bin").apply { writeBytes(ByteArray(5_000_000)) }
        val polls = AtomicInteger()
        val cancel = CancellationCheck { polls.incrementAndGet() > 3 }
        val r = copy(listOf(big), CollisionPolicy.SKIP, cancel)
        assertTrue(r.cancelled)
        assertEquals("no partial target or temp file may remain", 0, dst.list()!!.size)
        assertTrue(big.exists())
    }

    @Test fun `rename refuses to overwrite sibling`() {
        File(src, "b.txt").writeText("b")
        val a = File(src, "a.txt").apply { writeText("a") }
        val r = ops.rename(a.item(), "b.txt")
        assertTrue(r is AppResult.Failure && r.error is FileError.AlreadyExists)
        assertEquals("a", a.readText())
    }

    @Test fun `rename rejects path traversal names`() {
        val a = File(src, "a.txt").apply { writeText("a") }
        assertTrue(ops.rename(a.item(), "../evil.txt") is AppResult.Failure)
        assertTrue(a.exists())
    }

    @Test fun `create folder collision is an error not a silent reuse`() {
        assertTrue(ops.createFolder(src.ref(), "n") is AppResult.Success)
        val again = ops.createFolder(src.ref(), "n")
        assertTrue(again is AppResult.Failure && again.error is FileError.AlreadyExists)
    }

    @Test fun `delete removes tree and symlink is not followed`() {
        val outside = tmp.newFolder("outside").also { File(it, "keep.txt").writeText("keep") }
        val d = File(src, "d").apply { mkdirs() }
        File(d, "f").writeText("1")
        val link = File(d, "link").toPath()
        val linked = runCatching { java.nio.file.Files.createSymbolicLink(link, outside.toPath()) }.isSuccess
        val r = ops.delete(listOf(d.item()), NEVER_CANCEL)
        assertTrue(r.isCompleteSuccess); assertFalse(d.exists())
        if (linked) assertTrue("symlink target must survive", File(outside, "keep.txt").exists())
    }

    @Test fun `unreadable destination permission failure maps to error`() {
        if (System.getProperty("user.name") == "root") return // root ignores permission bits
        val ro = tmp.newFolder("ro").also { it.setWritable(false) }
        if (ro.canWrite()) { ro.setWritable(true); return } // e.g. Windows ignores the read-only flag on directories
        val f = File(src, "a").apply { writeText("1") }
        val r = ops.copy(listOf(f.item()), ro.ref(), CollisionPolicy.SKIP, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)
        ro.setWritable(true)
        assertEquals(1, r.failures.size)
    }

    @Test fun `create folder and file reject traversal and separator names`() {
        listOf("../escape", "a/b", "..", ".", "", "  ", "x\u0000y").forEach { n ->
            assertTrue("folder '$n' must be rejected", ops.createFolder(src.ref(), n) is AppResult.Failure)
            assertTrue("file '$n' must be rejected", ops.createFile(src.ref(), n, null) is AppResult.Failure)
        }
        assertFalse(File(src.parentFile, "escape").exists())
        assertEquals(0, src.list()!!.size)
    }
}
