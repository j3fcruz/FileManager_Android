package com.patronhubdevs.filemanager.core.filesystem

import org.junit.Assert.assertEquals
import org.junit.Test

class FileListProcessorTest {
    private fun f(name: String, dir: Boolean = false, size: Long = 0, date: Long = 0) =
        FileItem(FileRef.local("/x/$name"), name, dir, size, date, null)

    private val sample = listOf(
        f("b.txt", size = 5, date = 30), f("a.png", size = 50, date = 10), f("Zdir", dir = true),
        f(".hidden", size = 1), f("file10.txt"), f("file2.txt"),
    )

    @Test fun `hidden files are filtered unless requested`() {
        assertEquals(false, FileListProcessor.process(sample, ListOptions()).any { it.name == ".hidden" })
        assertEquals(true, FileListProcessor.process(sample, ListOptions(showHidden = true)).any { it.name == ".hidden" })
    }

    @Test fun `folders come first and natural order sorts file2 before file10`() {
        val names = FileListProcessor.process(sample, ListOptions()).map { it.name }
        assertEquals("Zdir", names.first())
        assertEquals(true, names.indexOf("file2.txt") < names.indexOf("file10.txt"))
    }

    @Test fun `sort by size descending`() {
        val r = FileListProcessor.process(sample, ListOptions(sort = SortSpec(SortField.SIZE, SortOrder.DESCENDING)))
        assertEquals("a.png", r.first { !it.isDirectory }.name)
    }

    @Test fun `extension filter keeps directories and matching files`() {
        val r = FileListProcessor.process(sample, ListOptions(extensions = setOf("png"))).map { it.name }
        assertEquals(listOf("Zdir", "a.png"), r)
    }

    @Test fun `name query is case insensitive`() {
        assertEquals(listOf("a.png"), FileListProcessor.process(sample, ListOptions(nameQuery = "A.P")).map { it.name })
    }

    @Test fun `type sort groups by extension`() {
        val r = FileListProcessor.process(sample, ListOptions(sort = SortSpec(SortField.TYPE))).filter { !it.isDirectory }.map { it.extension }
        assertEquals(r.sorted(), r)
    }
}
