package com.patronhubdevs.filemanager.core.common

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.AccessDeniedException

class CommonTest {
    private fun err(block: () -> Unit) = (runFileCatching("p", block) as AppResult.Failure).error

    @Test fun `exceptions map to typed errors`() {
        assertTrue(err { throw SecurityException("x") } is FileError.PermissionDenied)
        assertTrue(err { throw AccessDeniedException("x") } is FileError.PermissionDenied)
        assertTrue(err { throw FileNotFoundException("x") } is FileError.NotFound)
        assertTrue(err { throw java.nio.file.FileAlreadyExistsException("x") } is FileError.AlreadyExists)
        assertTrue(err { throw IOException("No space left on device") } is FileError.InsufficientSpace)
        assertTrue(err { throw IOException("boom") } is FileError.Io)
        assertTrue(err { throw IllegalArgumentException("bad name") } is FileError.InvalidOperation)
    }

    @Test fun `cancellation is never swallowed`() {
        try { runFileCatching { throw CancellationException("c") }; fail() } catch (_: CancellationException) { }
    }

    @Test fun `success passes value`() { assertEquals(5, (runFileCatching { 5 } as AppResult.Success).value) }

    @Test fun `size formatting`() {
        assertEquals("0 B", Formatters.size(0)); assertEquals("1023 B", Formatters.size(1023))
        assertTrue(Formatters.size(1024).startsWith("1")); assertEquals("—", Formatters.size(-1))
    }

    @Test fun `nav args survive any characters`() {
        listOf("/storage/emulated/0/a b/%41?x=1&y#z", "content://com.android.externalstorage.documents/tree/primary%3ADCIM/document/primary%3ADCIM%2Fa", "日本語/ファイル.txt", "").forEach {
            assertEquals(it, NavArg.decode(NavArg.encode(it)))
            assertTrue(NavArg.encode(it).all { c -> c.isLetterOrDigit() || c == '-' || c == '_' })
        }
    }
}
