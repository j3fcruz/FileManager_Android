package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.filesystem.ops.SingleFlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class SingleFlightTest {
    @Test fun `second acquire is refused until release`() {
        val f = SingleFlight()
        assertTrue(f.tryAcquire()); assertTrue(f.isActive)
        assertFalse(f.tryAcquire())
        f.release(); assertFalse(f.isActive)
        assertTrue(f.tryAcquire())
    }

    @Test fun `exactly one of many racing threads wins`() {
        repeat(50) {
            val f = SingleFlight(); val wins = AtomicInteger(); val start = CountDownLatch(1)
            val ts = List(16) { thread { start.await(); if (f.tryAcquire()) wins.incrementAndGet() } }
            start.countDown(); ts.forEach { it.join() }
            assertEquals(1, wins.get())
        }
    }

    @Test fun `release in finally frees the guard even when the job throws`() {
        val f = SingleFlight()
        assertTrue(f.tryAcquire())
        runCatching { try { error("boom") } finally { f.release() } }
        assertTrue("guard must be free after a failed job", f.tryAcquire())
    }
}

class StaleFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val hour = 3_600_000L

    private fun file(dir: File, name: String, ageMs: Long, now: Long): File =
        File(dir, name).apply { parentFile?.mkdirs(); writeText("x"); setLastModified(now - ageMs) }

    @Test fun `old files are deleted and fresh files are kept`() {
        val d = tmp.newFolder("share"); val now = System.currentTimeMillis()
        val old = file(d, "old.bin", 2 * hour, now); val fresh = file(d, "fresh.bin", 5 * 60_000, now)
        assertEquals(1, StaleFiles.purge(d, hour, now))
        assertFalse(old.exists()); assertTrue(fresh.exists())
    }

    @Test fun `nested stale files are removed and emptied directories are cleaned`() {
        val d = tmp.newFolder("share"); val now = System.currentTimeMillis()
        file(File(d, "a/b"), "x.bin", 3 * hour, now)
        file(File(d, "keep"), "y.bin", 1_000, now)
        assertEquals(1, StaleFiles.purge(d, hour, now))
        assertFalse(File(d, "a").exists()); assertTrue(File(d, "keep/y.bin").exists())
    }

    @Test fun `missing or non-directory input returns zero and does not throw`() {
        assertEquals(0, StaleFiles.purge(File(tmp.root, "nope"), hour))
        assertEquals(0, StaleFiles.purge(tmp.newFile("f"), hour))
    }

    @Test fun `never touches files outside the purged directory`() {
        val d = tmp.newFolder("share"); val sibling = tmp.newFolder("other"); val now = System.currentTimeMillis()
        val outside = file(sibling, "precious.bin", 10 * hour, now)
        file(d, "old.bin", 10 * hour, now)
        StaleFiles.purge(d, hour, now)
        assertTrue(outside.exists())
    }

    @Test fun `symlinks are not followed - the target survives`() {
        val d = tmp.newFolder("share"); val target = tmp.newFolder("target"); val now = System.currentTimeMillis()
        val precious = file(target, "precious.bin", 10 * hour, now)
        val link = File(d, "link")
        try { Files.createSymbolicLink(link.toPath(), target.toPath()) } catch (e: Exception) { assumeTrue("symlinks unsupported", false) }
        StaleFiles.purge(d, hour, now)
        assertTrue("target of a symlink must never be deleted", precious.exists())
    }
}
