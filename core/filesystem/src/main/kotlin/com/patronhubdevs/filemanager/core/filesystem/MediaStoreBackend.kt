package com.patronhubdevs.filemanager.core.filesystem

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.InputStream
import java.io.OutputStream

enum class MediaKind(val route: String, val label: String) {
    IMAGES("media://images", "Images"),
    VIDEOS("media://videos", "Videos"),
    AUDIO("media://audio", "Audio"),
    DOCUMENTS("media://documents", "Documents"),
    APKS("media://apks", "APK files"),
}

/**
 * Read-only virtual folders backed by MediaStore (no broad storage permission needed beyond the
 * READ_MEDIA_* / READ_EXTERNAL_STORAGE grants the OS requires for media).
 *
 * Honest limitation: on Android 11+ MediaStore only exposes NON-media files (documents, APKs)
 * that this app created; the Documents and APK views are therefore best-effort there. Full
 * access to those needs a SAF grant, which the dashboard offers for Downloads.
 */
class MediaStoreBackend(private val context: Context) : StorageBackend {

    fun kindOf(ref: FileRef): MediaKind? = MediaKind.entries.firstOrNull { it.route == ref.value }

    override fun listChildren(dir: FileRef, consumer: (FileItem) -> Unit) {
        val kind = kindOf(dir) ?: throw java.io.FileNotFoundException(dir.value)
        val (collection, selection, args) = when (kind) {
            MediaKind.IMAGES -> Triple(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null, null)
            MediaKind.VIDEOS -> Triple(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, null, null)
            MediaKind.AUDIO -> Triple(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null, null)
            MediaKind.DOCUMENTS -> Triple(
                filesCollection(),
                "${MediaStore.Files.FileColumns.MIME_TYPE} IN (?,?,?,?,?,?,?,?)",
                arrayOf(
                    "application/pdf", "text/plain", "application/msword",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-powerpoint", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                ),
            )
            MediaKind.APKS -> Triple(
                filesCollection(),
                "${MediaStore.Files.FileColumns.MIME_TYPE} = ?",
                arrayOf("application/vnd.android.package-archive"),
            )
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
        )
        val cursor = context.contentResolver.query(
            collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
        ) ?: return
        cursor.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = c.getString(1) ?: continue
                consumer(
                    FileItem(
                        ref = FileRef.saf(ContentUris.withAppendedId(collection, id).toString()),
                        name = name, isDirectory = false,
                        sizeBytes = c.getLong(3),
                        lastModified = c.getLong(4) * 1000,
                        mimeType = c.getString(2),
                        canWrite = false,
                    ),
                )
            }
        }
    }

    private fun filesCollection(): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Files.getContentUri("external")

    override fun stat(ref: FileRef): FileItem? = kindOf(ref)?.let {
        FileItem(ref, it.label, true, 0, 0, null, isHidden = false, canWrite = false)
    }

    private fun readOnly(): Nothing = throw UnsupportedOperationException("Virtual media folders are read-only")
    override fun openInput(ref: FileRef): InputStream = readOnly()
    override fun openOutput(ref: FileRef): OutputStream = readOnly()
    override fun createDirectory(parent: FileRef, name: String): FileRef = readOnly()
    override fun createFile(parent: FileRef, name: String, mimeType: String?): FileRef = readOnly()
    override fun delete(ref: FileRef): Boolean = readOnly()
    override fun rename(ref: FileRef, newName: String): FileRef = readOnly()
    override fun moveWithin(source: FileRef, sourceParent: FileRef, targetParent: FileRef): FileRef? = readOnly()
    override fun parentOf(ref: FileRef): FileRef? = null
    override fun availableBytes(ref: FileRef): Long = -1L
}
