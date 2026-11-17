package com.patronhubdevs.filemanager.core.filesystem

enum class FileCategory { IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, APK, TEXT, CODE, FOLDER, OTHER }

/** Pure-Kotlin extension → MIME table so classification works in plain JVM tests too. */
object MimeCategories {
    private val mimeByExt: Map<String, String> = buildMap {
        listOf("jpg", "jpeg").forEach { put(it, "image/jpeg") }
        put("png", "image/png"); put("gif", "image/gif"); put("webp", "image/webp")
        put("bmp", "image/bmp"); put("heic", "image/heic"); put("svg", "image/svg+xml")
        put("mp4", "video/mp4"); put("mkv", "video/x-matroska"); put("webm", "video/webm")
        put("3gp", "video/3gpp"); put("mov", "video/quicktime"); put("avi", "video/x-msvideo")
        put("mp3", "audio/mpeg"); put("m4a", "audio/mp4"); put("aac", "audio/aac")
        put("wav", "audio/wav"); put("flac", "audio/flac"); put("ogg", "audio/ogg"); put("opus", "audio/opus")
        put("pdf", "application/pdf")
        put("doc", "application/msword")
        put("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
        put("xls", "application/vnd.ms-excel")
        put("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        put("ppt", "application/vnd.ms-powerpoint")
        put("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation")
        put("odt", "application/vnd.oasis.opendocument.text")
        put("zip", "application/zip"); put("jar", "application/java-archive")
        put("apk", "application/vnd.android.package-archive")
        put("txt", "text/plain"); put("md", "text/markdown"); put("log", "text/plain")
        put("csv", "text/csv"); put("json", "application/json"); put("xml", "application/xml")
        put("html", "text/html"); put("htm", "text/html")
    }

    private val codeExt = setOf(
        "kt", "kts", "java", "py", "js", "ts", "c", "h", "cpp", "hpp", "cs", "go", "rs", "rb",
        "php", "swift", "sh", "bat", "sql", "yml", "yaml", "toml", "gradle", "css", "ini", "properties",
    )
    private val textExt = setOf("txt", "md", "log", "csv", "json", "xml")
    private val docExt = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "rtf")

    fun mimeFor(extension: String): String? = mimeByExt[extension.lowercase()]

    fun categoryOf(item: FileItem): FileCategory {
        if (item.isDirectory) return FileCategory.FOLDER
        val ext = item.extension
        val mime = item.mimeType ?: mimeFor(ext)
        return when {
            ext == "apk" -> FileCategory.APK
            ext in codeExt -> FileCategory.CODE
            mime?.startsWith("image/") == true -> FileCategory.IMAGE
            mime?.startsWith("video/") == true -> FileCategory.VIDEO
            mime?.startsWith("audio/") == true -> FileCategory.AUDIO
            ext in docExt -> FileCategory.DOCUMENT
            ext in setOf("zip", "jar") -> FileCategory.ARCHIVE
            ext in textExt || mime?.startsWith("text/") == true -> FileCategory.TEXT
            else -> FileCategory.OTHER
        }
    }

    /** HTML is deliberately NOT previewable in-app: never render untrusted markup. */
    fun isInlineTextPreviewable(item: FileItem): Boolean {
        val ext = item.extension
        return ext != "html" && ext != "htm" && ext != "svg" &&
            (ext in codeExt || ext in textExt)
    }
}
