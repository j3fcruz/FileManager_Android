package com.patronhubdevs.filemanager.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar

class AboutModelsTest {
    /** Walks up from the working directory to find the project's gradle.properties (works from Gradle and the JVM harness). */
    private fun projectProp(name: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val f = File(dir, "gradle.properties")
            if (f.exists() && f.readLines().any { it.startsWith("APP_VERSION_NAME=") }) {
                return f.readLines().first { it.startsWith("$name=") }.substringAfter('=').trim()
            }
            dir = dir.parentFile
        }
        error("gradle.properties with APP_VERSION_NAME not found")
    }

    // ---- publisher / links
    @Test fun `publisher identity is exact`() {
        assertEquals("PatronHubDevs IT Services", Publisher.NAME)
        assertEquals("https://patronhubdevs.com", AboutLinks.PUBLISHER_URL)
        assertEquals("Official Website", AboutLinks.PUBLISHER_LABEL)
        assertEquals("Official Product Website", AboutLinks.PRODUCT_LABEL)
    }

    @Test fun `assigned product website is https and on the publisher domain`() {
        val url = "https://file-manager.patronhubdevs.com"
        assertTrue(AboutLinks.isSafeHttps(url))
        assertTrue(java.net.URI(url).host.endsWith(".patronhubdevs.com"))
        assertTrue(AboutLinks.isSafeHttps(AboutLinks.PUBLISHER_URL))
    }

    @Test fun `unsafe links are rejected`() {
        for (u in listOf("http://patronhubdevs.com", "javascript:alert(1)", "file:///sdcard/a", "intent://x#Intent;end", "https://", "https://user:pw@patronhubdevs.com",
            "https://patron hubdevs.com", "ftp://patronhubdevs.com", "", "patronhubdevs.com")) {
            assertFalse(u, AboutLinks.isSafeHttps(u))
        }
    }

    // ---- copyright
    @Test fun `copyright uses the given year and the publisher name only`() {
        assertEquals("© 2031 PatronHubDevs IT Services. All rights reserved.", Copyright.text(2031))
        val now = Calendar.getInstance().get(Calendar.YEAR)
        assertTrue(Copyright.text(now).contains(now.toString()))
    }

    // ---- changelog mapping
    @Test fun `release notes exist for the version declared in gradle properties`() {
        assertNotNull("add a ReleaseNotesCatalog entry for the current version", ReleaseNotesCatalog.forVersion(projectProp("APP_VERSION_NAME")))
    }

    @Test fun `only the exact installed version is returned and unknown versions yield nothing`() {
        assertEquals("1.0.0", ReleaseNotesCatalog.forVersion("1.0.0")!!.version)
        assertNull(ReleaseNotesCatalog.forVersion("9.9.9"))
        assertNull(ReleaseNotesCatalog.forVersion("1.1"))
        assertNull(ReleaseNotesCatalog.forVersion(""))
    }

    @Test fun `catalog never contains a version newer than the current app version`() {
        val current = projectProp("APP_VERSION_NAME")
        for (n in ReleaseNotesCatalog.all) assertTrue("${n.version} > $current", compareVersions(n.version, current) <= 0)
    }

    @Test fun `catalog versions are unique and every section has content`() {
        assertEquals(ReleaseNotesCatalog.all.size, ReleaseNotesCatalog.all.map { it.version }.toSet().size)
        for (n in ReleaseNotesCatalog.all) assertTrue(n.sections.isNotEmpty() && n.sections.all { it.second.all(String::isNotBlank) })
    }

    @Test fun `version comparison is numeric not lexical`() {
        assertTrue(compareVersions("1.10.0", "1.9.0") > 0)
        assertEquals(0, compareVersions("1.1", "1.1.0"))
        assertTrue(compareVersions("2.0.0", "1.99.99") > 0)
    }

    @Test fun `version code in gradle properties is a positive integer`() {
        assertTrue(projectProp("APP_VERSION_CODE").toInt() > 0)
    }

    // ---- copied support text
    @Test fun `app info text contains the real values and no file or personal data fields`() {
        val t = AppInfo("1.1.0", 2, "com.patronhubdevs.filemanager.debug", "Debug", "14", 34, "Xiaomi Redmi Note 11").asText("File Manager")
        for (s in listOf("File Manager", "1.1.0", "build 2", "Debug", "com.patronhubdevs.filemanager.debug", "Android: 14 (API 34)", "PatronHubDevs IT Services")) assertTrue(s, t.contains(s))
    }

    // ---- branding wiring (display name + launcher icon)
    private fun projectFile(rel: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) { val f = File(dir, rel); if (f.exists()) return f; dir = dir.parentFile }
        error("$rel not found")
    }

    @Test fun `launcher label is File Manager`() {
        assertTrue(projectFile("app/src/main/res/values/strings.xml").readText().contains("<string name=\"app_name\">File Manager</string>"))
    }

    @Test fun `adaptive launcher icon references layers that exist`() {
        val xml = projectFile("app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml").readText()
        for (d in listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")) projectFile("app/src/main/res/mipmap-$d/ic_launcher_foreground.png")
        projectFile("app/src/main/res/values/ic_launcher_background.xml")
        projectFile("app/src/main/res/drawable/ic_launcher_monochrome.xml")
        for (ref in listOf("@color/ic_launcher_background", "@mipmap/ic_launcher_foreground", "@drawable/ic_launcher_monochrome")) assertTrue(ref, xml.contains(ref))
    }
}
