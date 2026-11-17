package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.filesystem.archive.UnsafeArchiveException
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipEngine
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipLimits
import com.patronhubdevs.filemanager.core.filesystem.archive.ZipSafety
import com.patronhubdevs.filemanager.core.filesystem.ops.CancellationCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var out: File
    private lateinit var work: File

    @Before fun setUp() { out = tmp.newFolder("out"); work = tmp.newFolder("work") }

    private fun zipOf(vararg entries: Pair<String, ByteArray>, name: String = "t.zip"): File {
        val f = File(work, name)
        ZipOutputStream(f.outputStream()).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return f
    }

    private fun extract(zip: File, limits: ZipLimits = ZipLimits(), only: Set<String>? = null, cancel: CancellationCheck = NEVER_CANCEL) =
        ZipEngine(LocalRouter(), limits).extract(zip.ref(), out.ref(), only, NO_PROGRESS, cancel)

    private fun outsideEscape(): Boolean = File(tmp.root, "evil.txt").exists() || File(work, "evil.txt").exists() || File(out.parentFile, "evil.txt").exists()

    // ---- ZIP Slip / path safety ----

    @Test fun `ZipSlip dot-dot entry is rejected and nothing escapes`() {
        val z = zipOf("../evil.txt" to "x".toByteArray())
        val r = extract(z)
        assertTrue(r.error is FileError.UnsafeArchive); assertFalse(outsideEscape()); assertEquals(0, out.list()!!.size)
    }

    @Test fun `nested traversal and backslash variants are rejected`() {
        listOf("a/../../evil.txt", "..\\evil.txt", "a\\..\\..\\evil.txt", "/abs/evil.txt", "C:\\evil.txt", "a/b/../../../evil.txt").forEach { n ->
            try { ZipSafety.safeSegments(n); fail("accepted unsafe name: $n") } catch (_: UnsafeArchiveException) { }
        }
    }

    @Test fun `NUL and over-deep and over-long names are rejected`() {
        val bad = listOf("a\u0000b.txt", List(100) { "d" }.joinToString("/") + "/f", "x".repeat(300))
        bad.forEach { n -> try { ZipSafety.safeSegments(n); fail("accepted: ${n.take(20)}") } catch (_: UnsafeArchiveException) { } }
    }

    @Test fun `safe names normalize`() {
        assertEquals(listOf("a", "b.txt"), ZipSafety.safeSegments("./a//b.txt"))
        assertEquals(listOf("dir", "file.txt"), ZipSafety.safeSegments("dir\\file.txt"))
    }

    @Test fun `malicious entry after a safe one keeps the safe file but reports the error`() {
        val z = zipOf("ok.txt" to "ok".toByteArray(), "../evil.txt" to "x".toByteArray())
        val r = extract(z)
        assertTrue(r.error is FileError.UnsafeArchive); assertFalse(outsideEscape())
        assertEquals(1, r.extractedFiles)
    }

    // ---- bombs & limits ----

    @Test fun `decompression bomb is stopped by ratio limit and leaves no partial file`() {
        val z = zipOf("bomb.bin" to ByteArray(20_000_000)) // compresses ~1000:1
        val r = extract(z, ZipLimits(ratioFloorBytes = 1_000_000, maxRatio = 50))
        assertTrue("expected unsafe archive, got ${r.error}", r.error is FileError.UnsafeArchive)
        assertEquals(0, out.list()!!.size)
    }

    @Test fun `total size limit is enforced on actual bytes`() {
        val z = zipOf("a" to ByteArray(600_000) { it.toByte() }, "b" to ByteArray(600_000) { (it * 7).toByte() })
        val r = extract(z, ZipLimits(maxTotalBytes = 1_000_000))
        assertTrue(r.error is FileError.UnsafeArchive)
    }

    @Test fun `per-entry size limit is enforced`() {
        val z = zipOf("a" to ByteArray(500_000) { it.toByte() })
        assertTrue(extract(z, ZipLimits(maxEntryBytes = 100_000)).error is FileError.UnsafeArchive)
    }

    @Test fun `entry count limit is enforced`() {
        val z = zipOf(*Array(50) { "f$it.txt" to "x".toByteArray() })
        assertTrue(extract(z, ZipLimits(maxEntries = 10)).error is FileError.UnsafeArchive)
    }

    // ---- malformed ----

    @Test fun `non-zip file is an invalid archive`() {
        val f = File(work, "fake.zip").apply { writeText("this is not a zip") }
        val r = ZipEngine(LocalRouter()).list(f.ref())
        assertTrue(r is AppResult.Failure && r.error is FileError.InvalidArchive)
    }

    @Test fun `truncated archive is reported not silently accepted`() {
        val full = zipOf("a.txt" to ByteArray(100_000) { (it % 13).toByte() })
        val cut = File(work, "cut.zip").apply { writeBytes(full.readBytes().copyOf(full.length().toInt() / 2)) }
        val r = extract(cut)
        assertNotNull("truncated archive must surface an error", r.error)
    }

    @Test fun `empty file is invalid`() {
        val f = File(work, "empty.zip").apply { writeBytes(ByteArray(0)) }
        assertTrue(ZipEngine(LocalRouter()).list(f.ref()) is AppResult.Failure)
    }

    // ---- behaviour ----

    @Test fun `extraction keeps existing files by using numbered names`() {
        File(out, "a.txt").writeText("existing")
        val r = extract(zipOf("a.txt" to "new".toByteArray()))
        assertEquals(null, r.error)
        assertEquals("existing", File(out, "a.txt").readText()); assertEquals("new", File(out, "a (1).txt").readText())
    }

    @Test fun `selective extraction only writes selected entries`() {
        val z = zipOf("a.txt" to "A".toByteArray(), "d/b.txt" to "B".toByteArray(), "c.txt" to "C".toByteArray())
        val r = extract(z, only = setOf("d/b.txt"))
        assertEquals(1, r.extractedFiles)
        assertEquals("B", File(out, "d/b.txt").readText()); assertFalse(File(out, "a.txt").exists())
    }

    @Test fun `cancellation during extraction leaves no partial file`() {
        val z = zipOf("big.bin" to ByteArray(3_000_000) { (it * 31).toByte() })
        val polls = AtomicInteger()
        val r = extract(z, cancel = CancellationCheck { polls.incrementAndGet() > 4 })
        assertTrue(r.cancelled); assertEquals(0, out.list()!!.size)
    }

    @Test fun `create then list then extract round trip`() {
        val srcDir = tmp.newFolder("srcdir").also { File(it, "sub").mkdirs(); File(it, "sub/n.txt").writeText("nested"); File(it, "r.txt").writeText("root") }
        val engine = ZipEngine(LocalRouter())
        val made = engine.create(listOf(srcDir.item()), work.ref(), "made.zip", NO_PROGRESS, NEVER_CANCEL)
        assertTrue(made is AppResult.Success)
        val zipRef = (made as AppResult.Success).value
        val names = (engine.list(zipRef) as AppResult.Success).value.map { it.name }
        assertTrue(names.contains("srcdir/sub/n.txt")); assertTrue(names.contains("srcdir/r.txt"))
        val r = engine.extract(zipRef, out.ref(), null, NO_PROGRESS, NEVER_CANCEL)
        assertEquals(null, r.error)
        assertEquals("nested", File(out, "srcdir/sub/n.txt").readText())
        assertEquals(listOf("made.zip"), work.list()!!.filter { it.endsWith(".zip") && it == "made.zip" })
        assertFalse("no temp part files", work.list()!!.any { it.contains("phd-part") })
    }

    @Test fun `created archive is not placed inside itself when destination is inside source`() {
        val srcDir = tmp.newFolder("self").also { File(it, "a.txt").writeText("a") }
        val r = ZipEngine(LocalRouter()).create(listOf(srcDir.item()), srcDir.ref(), "self.zip", NO_PROGRESS, NEVER_CANCEL)
        assertTrue("creation must succeed, got $r", r is AppResult.Success)
        val names = (ZipEngine(LocalRouter()).list((r as AppResult.Success).value) as AppResult.Success).value.map { it.name }
        assertTrue(names.contains("self/a.txt"))
        assertFalse(names.any { it.endsWith("self.zip") || it.contains("phd-part") })
    }

    // Regression: fsync used to run on an already-closed stream, so EVERY local ZIP creation failed.
    @Test fun `regression - zip creation on local storage succeeds and leaves no temp file`() {
        val d = tmp.newFolder("reg").also { File(it, "f.txt").writeText("hello") }
        val r = ZipEngine(LocalRouter()).create(listOf(d.item()), work.ref(), "reg.zip", NO_PROGRESS, NEVER_CANCEL)
        assertTrue("got $r", r is AppResult.Success)
        assertEquals(listOf("reg.zip"), work.list()!!.sorted())
    }

    @Test fun `entry path that conflicts with an existing file is rejected not merged`() {
        File(out, "a").writeText("I am a file")
        val r = extract(zipOf("a/b.txt" to "x".toByteArray()))
        assertTrue("got ${r.error}", r.error is FileError.UnsafeArchive)
        assertEquals("I am a file", File(out, "a").readText())
    }

    @Test fun `directory entries with traversal are rejected`() {
        val f = File(work, "d.zip")
        ZipOutputStream(f.outputStream()).use { z -> z.putNextEntry(ZipEntry("../../outdir/")); z.closeEntry() }
        assertTrue(extract(f).error is FileError.UnsafeArchive)
        assertFalse(File(tmp.root.parentFile, "outdir").exists())
    }

    @Test fun `listing flags a malicious archive`() {
        val z = zipOf("ok.txt" to "1".toByteArray(), "../evil.txt" to "x".toByteArray())
        val r = ZipEngine(LocalRouter()).list(z.ref())
        assertTrue(r is AppResult.Failure && r.error is FileError.UnsafeArchive)
    }
}
