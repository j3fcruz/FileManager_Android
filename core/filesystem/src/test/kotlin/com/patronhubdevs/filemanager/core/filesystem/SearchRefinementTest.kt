package com.patronhubdevs.filemanager.core.filesystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRefinementTest {
    private fun f(name: String, size: Long = 1, mod: Long = 0, dir: Boolean = false) =
        FileItem(FileRef("/x/$name"), name, dir, size, mod, null)

    private val items = listOf(
        f("b.jpg", 10, 5), f("A.png", 30, 9), f("clip.mp4", 500, 1), f("song.mp3", 20, 7),
        f("report.pdf", 40, 3), f("notes.txt", 2, 8), f("app.apk", 900, 2), f("x.zip", 70, 4),
        f("Docs", 0, 6, dir = true), f("main.kt", 3, 10),
    )

    @Test fun allKeepsEverythingInOriginalOrder() {
        assertEquals(items, SearchRefiner.apply(items, TypeFilter.ALL, SearchSort.RELEVANCE))
    }

    @Test fun imagesFilter() {
        assertEquals(listOf("b.jpg", "A.png"), SearchRefiner.apply(items, TypeFilter.IMAGES, SearchSort.RELEVANCE).map { it.name })
    }

    @Test fun documentsIncludeTextAndCode() {
        val n = SearchRefiner.apply(items, TypeFilter.DOCUMENTS, SearchSort.RELEVANCE).map { it.name }.toSet()
        assertEquals(setOf("report.pdf", "notes.txt", "main.kt"), n)
    }

    @Test fun foldersFilterOnlyFolders() {
        assertEquals(listOf("Docs"), SearchRefiner.apply(items, TypeFilter.FOLDERS, SearchSort.RELEVANCE).map { it.name })
    }

    @Test fun otherSingleCategoryFilters() {
        assertEquals(listOf("clip.mp4"), SearchRefiner.apply(items, TypeFilter.VIDEOS, SearchSort.RELEVANCE).map { it.name })
        assertEquals(listOf("song.mp3"), SearchRefiner.apply(items, TypeFilter.AUDIO, SearchSort.RELEVANCE).map { it.name })
        assertEquals(listOf("x.zip"), SearchRefiner.apply(items, TypeFilter.ARCHIVES, SearchSort.RELEVANCE).map { it.name })
        assertEquals(listOf("app.apk"), SearchRefiner.apply(items, TypeFilter.APKS, SearchSort.RELEVANCE).map { it.name })
    }

    @Test fun nameSortFoldersFirstCaseInsensitive() {
        val r = SearchRefiner.apply(items, TypeFilter.ALL, SearchSort.NAME).map { it.name }
        assertEquals("Docs", r.first())
        assertEquals(listOf("A.png", "app.apk", "b.jpg"), r.subList(1, 4))
    }

    @Test fun newestSort() {
        val r = SearchRefiner.apply(items, TypeFilter.ALL, SearchSort.NEWEST).map { it.lastModified }
        assertEquals(r.sortedDescending(), r)
    }

    @Test fun largestSortPutsFoldersLast() {
        val r = SearchRefiner.apply(items, TypeFilter.ALL, SearchSort.LARGEST)
        assertEquals("app.apk", r.first().name)
        assertEquals("Docs", r.last().name)
    }

    @Test fun countsMatchFilters() {
        val c = SearchRefiner.counts(items)
        assertEquals(items.size, c[TypeFilter.ALL])
        assertEquals(2, c[TypeFilter.IMAGES])
        assertEquals(3, c[TypeFilter.DOCUMENTS])
        assertEquals(1, c[TypeFilter.FOLDERS])
    }

    @Test fun emptyInputIsSafe() {
        assertTrue(SearchRefiner.apply(emptyList(), TypeFilter.IMAGES, SearchSort.LARGEST).isEmpty())
    }

    @Test fun recentAddsNewestFirstAndDeduplicatesIgnoringCase() {
        var l = emptyList<String>()
        l = RecentSearches.add(l, "invoice"); l = RecentSearches.add(l, "photo"); l = RecentSearches.add(l, "INVOICE")
        assertEquals(listOf("INVOICE", "photo"), l)
    }

    @Test fun recentCapsAndIgnoresShortOrBlank() {
        var l = emptyList<String>()
        for (i in 1..12) l = RecentSearches.add(l, "query$i")
        assertEquals(RecentSearches.MAX, l.size)
        assertEquals("query12", l.first())
        assertEquals(l, RecentSearches.add(l, " "))
        assertEquals(l, RecentSearches.add(l, "a"))
    }

    @Test fun recentStripsNewlinesAndRoundTrips() {
        val l = RecentSearches.add(emptyList(), "bad\nquery ")
        assertEquals(listOf("bad query"), l)
        assertEquals(l, RecentSearches.decode(RecentSearches.encode(l)))
        assertEquals(emptyList<String>(), RecentSearches.decode(null))
        assertEquals(listOf("a1", "b1"), RecentSearches.decode("a1\n\nA1\nb1"))
    }
}
