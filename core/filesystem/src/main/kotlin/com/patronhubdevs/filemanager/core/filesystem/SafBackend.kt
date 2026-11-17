package com.patronhubdevs.filemanager.core.filesystem

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException

/**
 * Storage Access Framework backend. Uses DocumentsContract directly for listing (one cursor query
 * per directory instead of DocumentFile's per-child queries, which is very slow on big folders).
 */
class SafBackend(private val context: Context) : StorageBackend {

    private val resolver: ContentResolver get() = context.contentResolver

    private fun uri(ref: FileRef): Uri = Uri.parse(ref.value)

    private fun childrenUri(dir: Uri): Uri {
        val docId = if (DocumentsContract.isDocumentUri(context, dir)) DocumentsContract.getDocumentId(dir)
        else DocumentsContract.getTreeDocumentId(dir)
        return DocumentsContract.buildChildDocumentsUriUsingTree(dir, docId)
    }

    /** A tree URI picked by the user must be converted to its root document URI before use. */
    private fun asDocumentUri(u: Uri): Uri =
        if (DocumentsContract.isDocumentUri(context, u)) u
        else DocumentsContract.buildDocumentUriUsingTree(u, DocumentsContract.getTreeDocumentId(u))

    override fun listChildren(dir: FileRef, consumer: (FileItem) -> Unit) {
        val parent = asDocumentUri(uri(dir))
        val parentId = DocumentsContract.getDocumentId(parent)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, parentId)
        val cursor = resolver.query(children, PROJECTION, null, null, null)
            ?: throw IOException("Provider returned no cursor")
        cursor.use { c ->
            // Some providers signal failure via cursor extras and return zero rows. Without this
            // check a failed query is indistinguishable from an empty folder.
            c.extras?.getString(DocumentsContract.EXTRA_ERROR)?.let { throw IOException(it) }
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1) ?: continue
                val mime = c.getString(2)
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val flags = c.getInt(5)
                consumer(
                    FileItem(
                        ref = FileRef.saf(DocumentsContract.buildDocumentUriUsingTree(parent, id).toString()),
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir || c.isNull(4)) 0L else c.getLong(4),
                        lastModified = if (c.isNull(3)) 0L else c.getLong(3),
                        mimeType = if (isDir) null else mime,
                        canWrite = flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE != 0 ||
                            flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE != 0,
                    ),
                )
            }
        }
    }

    /** MediaStore item URIs (content://media/...) are not documents; query OpenableColumns. */
    private fun statMedia(u: Uri): FileItem? {
        val cols = arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE)
        val c = resolver.query(u, cols, null, null, null) ?: return null
        c.use {
            if (!it.moveToFirst()) return null
            val name = it.getString(0) ?: return null
            val ext = name.substringAfterLast('.', "")
            return FileItem(
                FileRef.saf(u.toString()), name, false,
                if (it.isNull(1)) 0L else it.getLong(1), 0L,
                resolver.getType(u) ?: MimeCategories.mimeFor(ext), canWrite = false,
            )
        }
    }

    override fun stat(ref: FileRef): FileItem? {
        if (uri(ref).authority == android.provider.MediaStore.AUTHORITY) return statMedia(uri(ref))
        val u = asDocumentUri(uri(ref))
        val cursor = try {
            resolver.query(u, PROJECTION, null, null, null)
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: FileNotFoundException) {
            null
        } ?: return null
        cursor.use { c ->
            if (!c.moveToFirst()) return null
            val mime = c.getString(2)
            val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
            return FileItem(
                ref = FileRef.saf(u.toString()),
                name = c.getString(1) ?: "",
                isDirectory = isDir,
                sizeBytes = if (isDir || c.isNull(4)) 0L else c.getLong(4),
                lastModified = if (c.isNull(3)) 0L else c.getLong(3),
                mimeType = if (isDir) null else mime,
            )
        }
    }

    override fun openInput(ref: FileRef): InputStream =
        resolver.openInputStream(uri(ref)) ?: throw FileNotFoundException(ref.value)

    // "wt" truncates; plain "w" may leave stale trailing bytes on some providers.
    override fun openOutput(ref: FileRef): OutputStream =
        resolver.openOutputStream(uri(ref), "wt") ?: throw FileNotFoundException(ref.value)

    override fun createDirectory(parent: FileRef, name: String): FileRef =
        create(parent, name, DocumentsContract.Document.MIME_TYPE_DIR)

    override fun createFile(parent: FileRef, name: String, mimeType: String?): FileRef =
        create(parent, name, mimeType ?: "application/octet-stream")

    private fun create(parent: FileRef, name: String, mime: String): FileRef {
        LocalBackend.requireSafeName(name)
        val p = asDocumentUri(uri(parent))
        // SAF providers silently auto-rename on collision ("a (1).txt"); detect it ourselves
        // so behaviour matches the local backend and callers get an honest AlreadyExists.
        if (childExists(p, name)) throw FileAlreadyExistsException(name)
        val created = DocumentsContract.createDocument(resolver, p, mime, name)
            ?: throw IOException("Provider refused to create '$name'")
        return FileRef.saf(created.toString())
    }

    private fun childExists(parentDoc: Uri, name: String): Boolean {
        var found = false
        listChildren(FileRef.saf(parentDoc.toString())) { if (it.name == name) found = true }
        return found
    }

    override fun delete(ref: FileRef): Boolean = try {
        DocumentsContract.deleteDocument(resolver, uri(ref))
    } catch (e: FileNotFoundException) {
        true // already gone
    }

    override fun rename(ref: FileRef, newName: String): FileRef {
        LocalBackend.requireSafeName(newName)
        val u = uri(ref)
        val parent = parentOf(ref)
        if (parent != null && childExists(asDocumentUri(uri(parent)), newName)) {
            throw FileAlreadyExistsException(newName)
        }
        val renamed = DocumentsContract.renameDocument(resolver, u, newName)
            ?: throw IOException("Provider does not support rename")
        return FileRef.saf(renamed.toString())
    }

    override fun moveWithin(source: FileRef, sourceParent: FileRef, targetParent: FileRef): FileRef? = try {
        DocumentsContract.moveDocument(
            resolver, uri(source), asDocumentUri(uri(sourceParent)), asDocumentUri(uri(targetParent)),
        )?.let { FileRef.saf(it.toString()) }
    } catch (e: UnsupportedOperationException) {
        null
    } catch (e: IllegalStateException) {
        null
    }

    override fun parentOf(ref: FileRef): FileRef? {
        // DocumentsContract has no direct parent query for tree URIs; callers (browser) track
        // the parent chain themselves. Returning null makes that contract explicit.
        return null
    }

    override fun availableBytes(ref: FileRef): Long = -1L // not exposed by SAF providers

    companion object {
        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_FLAGS,
        )
    }
}

/** Persists and tracks SAF tree grants across process death. */
class SafPermissionStore(private val context: Context) {
    /** Returns false (never throws) if the provider refuses a persistable grant. */
    fun persist(treeUri: Uri): Boolean {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return try {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    fun release(treeUri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    /** Only grants that still exist; the OS drops them when the volume/provider is removed. */
    fun persistedTrees(): List<Uri> = context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
        .map { it.uri }
}

class DefaultBackendRouter(
    private val local: LocalBackend,
    private val saf: SafBackend,
    private val media: MediaStoreBackend,
) : BackendRouter {
    override fun backendFor(ref: FileRef): StorageBackend = when {
        ref.isMedia -> media
        ref.isSaf -> saf
        else -> local
    }
}
