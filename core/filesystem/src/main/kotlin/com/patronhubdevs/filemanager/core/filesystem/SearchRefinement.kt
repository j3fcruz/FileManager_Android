package com.patronhubdevs.filemanager.core.filesystem

/** Result-type filter shown as chips in Search. Pure logic so it is unit-testable on the JVM. */
enum class TypeFilter(val categories: Set<FileCategory>?) {
    ALL(null),
    FOLDERS(setOf(FileCategory.FOLDER)),
    IMAGES(setOf(FileCategory.IMAGE)),
    VIDEOS(setOf(FileCategory.VIDEO)),
    AUDIO(setOf(FileCategory.AUDIO)),
    DOCUMENTS(setOf(FileCategory.DOCUMENT, FileCategory.TEXT, FileCategory.CODE)),
    ARCHIVES(setOf(FileCategory.ARCHIVE)),
    APKS(setOf(FileCategory.APK)),
}

enum class SearchSort { RELEVANCE, NAME, NEWEST, LARGEST }

object SearchRefiner {
    /**
     * Filters then orders [items]. RELEVANCE keeps the engine's discovery order (stable), so the
     * result never reorders unexpectedly while a search is still streaming in. Folders are listed
     * first for name sorting only, matching the file browser.
     */
    fun apply(items: List<FileItem>, filter: TypeFilter, sort: SearchSort): List<FileItem> {
        val allowed = filter.categories
        val filtered = if (allowed == null) items else items.filter { MimeCategories.categoryOf(it) in allowed }
        return when (sort) {
            SearchSort.RELEVANCE -> filtered
            SearchSort.NAME -> filtered.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            SearchSort.NEWEST -> filtered.sortedByDescending { it.lastModified }
            SearchSort.LARGEST -> filtered.sortedByDescending { if (it.isDirectory) -1L else it.sizeBytes }
        }
    }

    /** Count per filter, so chips can disable themselves when they would show nothing. */
    fun counts(items: List<FileItem>): Map<TypeFilter, Int> =
        TypeFilter.entries.associateWith { f ->
            val allowed = f.categories
            if (allowed == null) items.size else items.count { MimeCategories.categoryOf(it) in allowed }
        }
}

/** Recent-search list rules and storage encoding. Queries are local-only and user-clearable. */
object RecentSearches {
    const val MAX = 8
    private const val SEP = '\n'

    /** Newest first, case-insensitive de-duplication, trimmed, single-line, capped. Blank queries are ignored. */
    fun add(current: List<String>, query: String, max: Int = MAX): List<String> {
        val q = query.replace('\n', ' ').replace('\r', ' ').trim()
        if (q.length < 2) return current
        return (listOf(q) + current.filterNot { it.equals(q, ignoreCase = true) }).take(max)
    }

    fun encode(list: List<String>): String = list.joinToString(SEP.toString())

    fun decode(raw: String?): List<String> =
        raw.orEmpty().split(SEP).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX)
}
