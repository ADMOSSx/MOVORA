package com.admoss.movora.data.saf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.IOException

class DocEntry(
    val docId: String,
    val name: String,
    /** -1 when the provider does not report a size. */
    val size: Long,
    val lastModified: Long,
    val mime: String,
    val flags: Int,
) {
    val isDir: Boolean get() = mime == DocumentsContract.Document.MIME_TYPE_DIR
    fun supports(flag: Int): Boolean = flags and flag != 0
}

/**
 * Thin wrapper over the Storage Access Framework for one user-selected folder tree. Everything goes through
 * DocumentsContract queries (never DocumentFile.listFiles, which is slow). Blocking: call from a worker thread.
 */
class SafDocs(private val context: Context, val treeUri: Uri) {
    private val resolver get() = context.contentResolver
    val rootDocId: String = DocumentsContract.getTreeDocumentId(treeUri)

    fun docUri(docId: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

    fun list(dirDocId: String): List<DocEntry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
        val out = ArrayList<DocEntry>()
        resolver.query(children, PROJECTION, null, null, null)?.use { c ->
            while (c.moveToNext()) out += read(c)
        }
        return out
    }

    fun find(dirDocId: String, name: String): DocEntry? = list(dirDocId).firstOrNull { it.name == name }

    fun entry(docId: String): DocEntry? =
        resolver.query(docUri(docId), PROJECTION, null, null, null)?.use { c -> if (c.moveToFirst()) read(c) else null }

    /** Returns the document id of the named subfolder, creating it when missing. */
    fun createDir(parentDocId: String, name: String): String {
        find(parentDocId, name)?.takeIf { it.isDir }?.let { return it.docId }
        val uri = DocumentsContract.createDocument(resolver, docUri(parentDocId), DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?: throw IOException("could not create folder '$name'")
        return DocumentsContract.getDocumentId(uri)
    }

    fun ensureDirs(vararg names: String): String {
        var id = rootDocId
        for (n in names) id = createDir(id, n)
        return id
    }

    /** Creates an empty file; returns its document id, or null when the provider refused. */
    fun createFile(dirDocId: String, name: String, mime: String = "application/octet-stream"): String? =
        DocumentsContract.createDocument(resolver, docUri(dirDocId), mime, name)?.let { DocumentsContract.getDocumentId(it) }

    /** Renames a document; returns its (possibly new) document id, or null when the provider returned nothing. */
    fun rename(docId: String, newName: String): String? =
        DocumentsContract.renameDocument(resolver, docUri(docId), newName)?.let { DocumentsContract.getDocumentId(it) }

    fun delete(docId: String): Boolean = try {
        DocumentsContract.deleteDocument(resolver, docUri(docId))
    } catch (e: Exception) {
        false
    }

    fun openFd(docId: String, mode: String): ParcelFileDescriptor =
        resolver.openFileDescriptor(docUri(docId), mode) ?: throw IOException("the provider could not open the file")

    private fun read(c: android.database.Cursor) = DocEntry(
        docId = c.getString(0),
        name = c.getString(1) ?: "",
        size = if (c.isNull(2)) -1 else c.getLong(2),
        lastModified = if (c.isNull(3)) 0 else c.getLong(3),
        mime = c.getString(4) ?: "",
        flags = c.getInt(5),
    )

    private companion object {
        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_FLAGS,
        )
    }
}
