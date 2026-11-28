package com.patronhubdevs.filemanager.core.filesystem

import com.patronhubdevs.filemanager.core.common.AppResult
import com.patronhubdevs.filemanager.core.common.FileError
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.AccessEvent
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.AllFilesPolicy
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.StoragePolicy
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.StoragePolicy.Restriction
import com.patronhubdevs.filemanager.core.filesystem.ops.CollisionPolicy
import com.patronhubdevs.filemanager.core.filesystem.ops.FileOperations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val ME = "com.patronhubdevs.filemanager"

/** Restriction rules: what Android blocks is explained, never bypassed. */
class StoragePolicyTest {
    private fun r(path: String, sdk: Int) = StoragePolicy.restriction(path, ME, sdk)

    @Test fun `other apps data and obb are blocked on API 33+`() {
        assertEquals(Restriction.BLOCKED_APP_DIR, r("/storage/emulated/0/Android/data/com.other", 33))
        assertEquals(Restriction.BLOCKED_APP_DIR, r("/storage/emulated/0/Android/obb", 34))
        assertEquals(Restriction.BLOCKED_APP_DIR, r("/storage/1234-ABCD/Android/data", 33))
    }

    @Test fun `API 30-32 is likely blocked - try then explain`() {
        assertEquals(Restriction.LIKELY_BLOCKED_APP_DIR, r("/storage/emulated/0/Android/data", 30))
        assertEquals(Restriction.LIKELY_BLOCKED_APP_DIR, r("/storage/emulated/0/Android/obb/x", 32))
    }

    @Test fun `legacy API below 30 has no restriction`() {
        assertEquals(Restriction.NONE, r("/storage/emulated/0/Android/data/com.other", 29))
    }

    @Test fun `own app folder and Android media are never restricted`() {
        assertEquals(Restriction.NONE, r("/storage/emulated/0/Android/data/$ME/files", 34))
        assertEquals(Restriction.NONE, r("/storage/emulated/0/Android/media/com.other", 34))
    }

    @Test fun `a user folder named Android data is not mistaken for the protected one`() {
        assertEquals(Restriction.NONE, r("/storage/emulated/0/Documents/Android/data/x", 34))
        assertEquals(Restriction.NONE, r("/storage/emulated/0/Android2/data", 34))
    }

    @Test fun `case and separator variants are normalised`() {
        assertEquals(Restriction.BLOCKED_APP_DIR, r("/sdcard/android/DATA/com.other", 33))
        assertEquals(Restriction.BLOCKED_APP_DIR, r("/storage/emulated/0//Android/data/", 33))
    }

    @Test fun `ordinary shared folders are unrestricted`() {
        for (p in listOf("/storage/emulated/0", "/storage/emulated/0/DCIM", "/storage/emulated/0/Download/a")) {
            assertEquals(p, Restriction.NONE, r(p, 34))
        }
    }

    @Test fun `isAppDataOrObb`() {
        assertTrue(StoragePolicy.isAppDataOrObb("/storage/emulated/0/Android/obb"))
        assertFalse(StoragePolicy.isAppDataOrObb("/storage/emulated/0/Android/media"))
    }
}

/** Permission decisions: granted, denied, revoked, restart, never re-prompt. */
class AllFilesPolicyTest {
    @Test fun `granted then denied is a revocation`() {
        assertEquals(AccessEvent.REVOKED, AllFilesPolicy.event(everGranted = true, grantedNow = false))
    }

    @Test fun `denied then granted is a grant, and steady states are no event`() {
        assertEquals(AccessEvent.JUST_GRANTED, AllFilesPolicy.event(false, true))
        assertEquals(AccessEvent.NONE, AllFilesPolicy.event(true, true))
        assertEquals(AccessEvent.NONE, AllFilesPolicy.event(false, false))
    }

    @Test fun `onboarding is shown once and never again after being displayed`() {
        assertTrue(AllFilesPolicy.shouldShowOnboarding(grantedNow = false, promptShown = false))
        assertFalse("after it was shown (declined / back / process death)", AllFilesPolicy.shouldShowOnboarding(false, true))
        assertFalse("never when already granted", AllFilesPolicy.shouldShowOnboarding(true, false))
    }

    @Test fun `restart sequence - decline once then relaunch twice never prompts again`() {
        var shown = false
        fun launch(granted: Boolean): Boolean { val show = AllFilesPolicy.shouldShowOnboarding(granted, shown); if (show) shown = true; return show }
        assertTrue(launch(false))      // first run
        assertFalse(launch(false))     // restart, still declined
        assertFalse(launch(false))     // restart again
    }

    @Test fun `revocation does not re-open onboarding`() {
        var shown = true               // user saw onboarding earlier and enabled the permission
        assertFalse(AllFilesPolicy.shouldShowOnboarding(grantedNow = false, promptShown = shown))
    }

    @Test fun `routing uses the direct path only with permission, a root and a mounted volume - otherwise SAF`() {
        assertTrue(AllFilesPolicy.useDirectPath(true, hasRoot = true, mounted = true))
        assertFalse(AllFilesPolicy.useDirectPath(false, true, true))   // denied / revoked -> SAF fallback
        assertFalse(AllFilesPolicy.useDirectPath(true, false, true))
        assertFalse(AllFilesPolicy.useDirectPath(true, true, false))   // unmounted SD / USB
    }
}

/**
 * Full-storage browsing on the REAL filesystem engine: a temp dir stands in for a volume root.
 * (Android's runtime permission itself cannot be exercised on the JVM.)
 */
class FullStorageFlowTest {
    @get:Rule val tmp = TemporaryFolder()
    private val ops = FileOperations(LocalRouter())

    private fun repo(sdk: Int = 0) = DirectoryRepository(LocalRouter(), Dispatchers.Unconfined, ME, sdk)
    private fun list(dir: File, sdk: Int = 0): List<ListingEvent> = runBlocking { repo(sdk).list(dir.ref()).toList() }

    private fun names(events: List<ListingEvent>) =
        events.filterIsInstance<ListingEvent.Batch>().flatMap { it.items }.map { it.name }.sorted()

    @Test fun `browse lists files folders and hidden files, and the hidden filter works`() {
        val root = tmp.newFolder("root")
        File(root, "a.txt").writeText("a"); File(root, ".hidden").writeText("h"); File(root, "Dir").mkdirs()
        val ev = list(root)
        assertTrue(ev.last() is ListingEvent.Complete)
        assertEquals(listOf(".hidden", "Dir", "a.txt"), names(ev))
        val items = ev.filterIsInstance<ListingEvent.Batch>().flatMap { it.items }
        assertEquals(listOf("Dir", "a.txt"), FileListProcessor.process(items, ListOptions(showHidden = false)).map { it.name })
        assertEquals(3, FileListProcessor.process(items, ListOptions(showHidden = true)).size)
    }

    @Test fun `copy move rename delete work end to end on the shared-storage backend`() {
        val root = tmp.newFolder("vol"); val a = File(root, "A").apply { mkdirs() }; val b = File(root, "B").apply { mkdirs() }
        val f = File(a, "f.txt").apply { writeText("data") }
        assertTrue(ops.copy(listOf(f.item()), b.ref(), CollisionPolicy.SKIP, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL).isCompleteSuccess)
        assertEquals("data", File(b, "f.txt").readText())
        val moved = ops.move(listOf(File(b, "f.txt").item()), a.ref(), CollisionPolicy.RENAME, FAIL_ON_ASK, NO_PROGRESS, NEVER_CANCEL)
        assertTrue(moved.isCompleteSuccess); assertFalse(File(b, "f.txt").exists())
        val renamed = ops.rename(f.item(), "g.txt")
        assertTrue(renamed is AppResult.Success); assertTrue(File(a, "g.txt").exists())
        assertTrue(ops.delete(listOf(File(a, "g.txt").item()), NEVER_CANCEL).isCompleteSuccess)
        assertFalse(File(a, "g.txt").exists())
    }

    @Test fun `listing another apps Android data is explained, not shown as empty (API 33)`() {
        val ev = runBlocking { repo(33).list(FileRef.local("/storage/emulated/0/Android/data/com.other")).toList() }
        val failed = ev.single() as ListingEvent.Failed
        assertEquals(StoragePolicy.RESTRICTED_MESSAGE, failed.error.message)
    }

    @Test fun `an empty listing under a likely-blocked path (API 30-32) becomes an explanation, not an empty folder`() {
        val emptyBackend = object : StorageBackend by LocalBackend() {
            override fun listChildren(dir: FileRef, consumer: (FileItem) -> Unit) { /* provider returned nothing */ }
        }
        val r = DirectoryRepository(object : BackendRouter { override fun backendFor(ref: FileRef) = emptyBackend }, Dispatchers.Unconfined, ME, 31)
        val ev = runBlocking { r.list(FileRef.local("/storage/emulated/0/Android/data")).toList() }
        assertTrue(ev.single() is ListingEvent.Failed)
        // ...but a genuinely empty ordinary folder stays "empty".
        val ok = runBlocking { r.list(FileRef.local("/storage/emulated/0/DCIM")).toList() }
        assertTrue(ok.single() is ListingEvent.Complete)
    }

    @Test fun `own app-specific folder is listed normally even on API 34`() {
        val own = tmp.newFolder("own"); File(own, "x.txt").writeText("x")
        // Path shape differs from /storage/..., so policy says NONE and the real listing runs.
        assertEquals(listOf("x.txt"), names(list(own, 34)))
    }
}
