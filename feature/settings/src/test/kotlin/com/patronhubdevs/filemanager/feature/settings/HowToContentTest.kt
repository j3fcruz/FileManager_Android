package com.patronhubdevs.filemanager.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HowToContentTest {
    private val all get() = HowToContent.sections.flatMap { listOf(it.title, it.intro) + it.points }

    @Test fun coversEveryRequiredTopic() {
        val titles = HowToContent.sections.map { it.title.lowercase() }
        listOf("browsing", "selecting", "copy", "storage", "private", "smb").forEach { k -> assertTrue("missing $k", titles.any { k in it }) }
    }

    @Test fun titlesAreUniqueAndNothingIsBlank() {
        assertEquals(HowToContent.sections.size, HowToContent.sections.map { it.title }.toSet().size)
        all.forEach { assertTrue(it.isNotBlank()) }
        HowToContent.sections.forEach { assertTrue(it.points.isNotEmpty()) }
    }

    @Test fun neverPromisesUnsupportedProtocolsOrSecurityClaims() {
        val text = all.joinToString(" ")
        // SFTP/FTP/cloud may only appear in the sentence that says they are NOT available.
        assertTrue(text.contains("Only SMB is supported. SFTP, FTP and cloud services are not available."))
        assertEquals(1, Regex("SFTP").findAll(text).count())
        listOf("unbreakable", "military", "100% secure", "cannot be hacked", "guarantee").forEach { assertFalse(it, text.contains(it, ignoreCase = true)) }
    }

    @Test fun privateFolderTextDoesNotClaimItAsksForItsOwnPin() {
        val text = HowToContent.sections.first { "private" in it.title.lowercase() }.points.joinToString(" ")
        assertTrue(text.contains("does not ask for a separate PIN"))
    }

    @Test fun supportAndAboutUrlsPassTheSameHttpsValidation() {
        assertTrue(AboutLinks.isSafeHttps("https://file-manager.patronhubdevs.com"))
        assertFalse(AboutLinks.isSafeHttps("http://file-manager.patronhubdevs.com"))
    }
}
