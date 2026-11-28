package com.patronhubdevs.filemanager.feature.browser

import com.patronhubdevs.filemanager.feature.browser.install.InstallEvents
import com.patronhubdevs.filemanager.feature.browser.install.InstallOutcome
import com.patronhubdevs.filemanager.feature.browser.install.InstallStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallStatusTest {
    @Test fun `success carries the package name`() {
        assertEquals(InstallOutcome.Success("com.example"), InstallStatus.outcome(InstallStatus.SUCCESS, null, "com.example"))
    }

    @Test fun `user cancel is flagged and not an error`() {
        val o = InstallStatus.outcome(InstallStatus.ABORTED, "INSTALL_FAILED_ABORTED", null) as InstallOutcome.Failed
        assertTrue(o.cancelled)
    }

    @Test fun `known failures have specific actionable messages`() {
        fun msg(s: Int) = (InstallStatus.outcome(s, null, null) as InstallOutcome.Failed).also { assertFalse(it.cancelled) }.message
        assertTrue(msg(InstallStatus.CONFLICT).contains("Uninstall"))
        assertTrue(msg(InstallStatus.INCOMPATIBLE).contains("not compatible"))
        assertTrue(msg(InstallStatus.STORAGE).contains("storage"))
        assertTrue(msg(InstallStatus.INVALID).contains("invalid"))
        assertTrue(msg(InstallStatus.BLOCKED).contains("blocked"))
    }

    @Test fun `unknown failure includes the platform message only when present`() {
        assertEquals("Installation failed: boom", (InstallStatus.outcome(InstallStatus.FAILURE, "boom", null) as InstallOutcome.Failed).message)
        assertEquals("Installation failed.", (InstallStatus.outcome(99, " ", null) as InstallOutcome.Failed).message)
    }

    @Test fun `fingerprint is colon separated upper-case sha256`() {
        // SHA-256("") is a well-known constant.
        assertEquals(
            "E3:B0:C4:42:98:FC:1C:14:9A:FB:F4:C8:99:6F:B9:24:27:AE:41:E4:64:9B:93:4C:A4:95:99:1B:78:52:B8:55",
            InstallStatus.sha256Fingerprint(ByteArray(0)),
        )
    }

    @Test fun `events reach a collector`() = runBlocking {
        val job = async { InstallEvents.flow.first() }
        yield()
        InstallEvents.emit(InstallOutcome.Success("a.b"))
        assertEquals(InstallOutcome.Success("a.b"), job.await())
    }
}
