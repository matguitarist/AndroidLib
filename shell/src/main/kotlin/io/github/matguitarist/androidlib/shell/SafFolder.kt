package io.github.matguitarist.androidlib.shell

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reusable Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) folder helper.
 * Persists URI permissions across restarts, resolves folder display names, lists children,
 * and writes/replaces or creates files by MIME type.
 */
class SafFolder(context: Context) {
    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver

    /** Keeps read/write access to [tree] across restarts and app updates. */
    fun keep(tree: Uri) {
        runCatching {
            resolver.takePersistableUriPermission(
                tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    /** Releases persisted read/write access to [tree]. */
    fun release(tree: Uri) {
        runCatching {
            resolver.releasePersistableUriPermission(
                tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    /** True if this app still holds persisted write permission for [tree]. */
    fun hasWritePermission(tree: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission }

    /** Best-effort human-readable folder name derived purely from [tree]'s document ID (no I/O). */
    fun fallbackLabel(tree: Uri, defaultLabel: String = "Folder"): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
        val tail = docId?.substringAfter(':', docId)?.trim('/')
        return tail?.ifEmpty { null } ?: tree.lastPathSegment ?: defaultLabel
    }

    /** Queries the folder's live display name via [DocumentsContract], or null if gone/revoked. */
    suspend fun displayName(tree: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            resolver.query(folderUri(tree), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    /** Lists direct child documents in [tree] mapped by display name -> document URI. */
    suspend fun children(tree: Uri): Map<String, Uri> = withContext(Dispatchers.IO) {
        listChildrenSync(tree)
    }

    /**
     * Writes UTF-8 [text] as [name] in [tree] with [mimeType].
     * When [replaceExisting] is true, overwrites an existing child with the same name;
     * otherwise lets Android create a new unique document (e.g. `note (1).md`).
     */
    suspend fun writeText(
        tree: Uri,
        name: String,
        text: String,
        mimeType: String = "text/plain",
        replaceExisting: Boolean = true,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val existing = if (replaceExisting) listChildrenSync(tree)[name] else null
            val target = existing ?: DocumentsContract.createDocument(resolver, folderUri(tree), mimeType, name)
                ?: error("Could not create $name")
            resolver.openOutputStream(target, "wt")?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Could not open output stream for $name")
        }.isSuccess
    }

    /** Deletes the document at [documentUri]. */
    suspend fun delete(documentUri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching { DocumentsContract.deleteDocument(resolver, documentUri) }.getOrDefault(false)
    }

    private fun folderUri(tree: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun listChildrenSync(tree: Uri): Map<String, Uri> {
        val list = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val out = HashMap<String, Uri>()
        resolver.query(list, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                out[name] = DocumentsContract.buildDocumentUriUsingTree(tree, id)
            }
        }
        return out
    }
}
