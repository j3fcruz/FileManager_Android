package com.patronhubdevs.filemanager.core.filesystem

/**
 * Opaque reference to a file or directory.
 *  - Local: absolute filesystem path ("/storage/emulated/0/Download/a.txt"), only for locations
 *    the app can legitimately reach (app-private dirs, or paths the OS allows).
 *  - SAF: a content:// document URI string granted by the user through the system picker.
 *
 * Never assume a ref can be turned into a java.io.File; ask the router for a backend.
 */
@JvmInline
value class FileRef(val value: String) {
    val isSaf: Boolean get() = value.startsWith("content://")
    val isMedia: Boolean get() = value.startsWith("media://")
    val isLocal: Boolean get() = !isSaf && !isMedia

    companion object {
        fun local(path: String) = FileRef(path)
        fun saf(uri: String) = FileRef(uri)
    }
}

data class FileItem(
    val ref: FileRef,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val mimeType: String?,
    val isHidden: Boolean = name.startsWith("."),
    val canRead: Boolean = true,
    val canWrite: Boolean = true,
) {
    val extension: String get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
}

enum class SortField { NAME, SIZE, DATE, TYPE }
enum class SortOrder { ASCENDING, DESCENDING }

data class SortSpec(
    val field: SortField = SortField.NAME,
    val order: SortOrder = SortOrder.ASCENDING,
    /** Folders-first is the least surprising default for a file manager. */
    val foldersFirst: Boolean = true,
)

data class ListOptions(
    val showHidden: Boolean = false,
    /** Lowercase extensions without dot. Empty = no filter. Directories always pass. */
    val extensions: Set<String> = emptySet(),
    val nameQuery: String = "",
    val sort: SortSpec = SortSpec(),
)

/** Applies filtering + sorting. Pure function so it is unit-testable without Android. */
object FileListProcessor {
    fun process(items: List<FileItem>, options: ListOptions): List<FileItem> {
        val q = options.nameQuery.trim()
        val filtered = items.filter { item ->
            (options.showHidden || !item.isHidden) &&
                (q.isEmpty() || item.name.contains(q, ignoreCase = true)) &&
                (item.isDirectory || options.extensions.isEmpty() || item.extension in options.extensions)
        }
        return filtered.sortedWith(comparator(options.sort))
    }

    fun comparator(spec: SortSpec): Comparator<FileItem> {
        val byName = Comparator<FileItem> { a, b -> naturalCompare(a.name, b.name) }
        val primary: Comparator<FileItem> = when (spec.field) {
            SortField.NAME -> byName
            SortField.SIZE -> compareBy<FileItem> { it.sizeBytes }.then(byName)
            SortField.DATE -> compareBy<FileItem> { it.lastModified }.then(byName)
            SortField.TYPE -> compareBy<FileItem> { it.extension }.then(byName)
        }
        val directed = if (spec.order == SortOrder.DESCENDING) primary.reversed() else primary
        return if (spec.foldersFirst) {
            Comparator { a, b ->
                if (a.isDirectory != b.isDirectory) if (a.isDirectory) -1 else 1 else directed.compare(a, b)
            }
        } else directed
    }

    /** Case-insensitive compare where digit runs compare numerically ("file2" < "file10"). */
    fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ei = i
                while (ei < a.length && a[ei].isDigit()) ei++
                var ej = j
                while (ej < b.length && b[ej].isDigit()) ej++
                val na = a.substring(i, ei).trimStart('0')
                val nb = b.substring(j, ej).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
                i = ei
                j = ej
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }
}
