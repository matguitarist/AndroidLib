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
 * reads files, and writes/replaces or creates them by MIME type.
 *
 * Every call that takes a folder takes the picked tree or a folder inside it from [subfolder].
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
     * The folder at [path] ("Attachments/2026") inside [tree], made when it's missing and [create] is true.
     * Null when it's missing, can't be made, or a file has that name.
     */
    suspend fun subfolder(tree: Uri, path: String, create: Boolean = false): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            var current = folderUri(tree)
            for (part in path.split('/').filter { it.isNotEmpty() }) {
                val existing = listDocuments(current).firstOrNull { it.name == part }
                current = when {
                    existing != null -> existing.uri.takeIf { existing.mimeType == DocumentsContract.Document.MIME_TYPE_DIR }
                    create -> DocumentsContract.createDocument(resolver, current, DocumentsContract.Document.MIME_TYPE_DIR, part)
                    else -> null
                } ?: return@runCatching null
            }
            current
        }.getOrNull()
    }

    /** The bytes of [documentUri] (from [children]), or null when it's gone or can't be read. */
    suspend fun read(documentUri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { resolver.openInputStream(documentUri)?.use { it.readBytes() } }.getOrNull()
    }

    /** [read] as UTF-8 text. */
    suspend fun readText(documentUri: Uri): String? = read(documentUri)?.toString(Charsets.UTF_8)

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
    ): Boolean = write(tree, name, text.toByteArray(Charsets.UTF_8), mimeType, replaceExisting)

    /** [writeText] for bytes. A new file whose bytes couldn't be written is deleted, never left empty. */
    suspend fun write(
        tree: Uri,
        name: String,
        bytes: ByteArray,
        mimeType: String = "application/octet-stream",
        replaceExisting: Boolean = true,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val existing = if (replaceExisting) listChildrenSync(tree)[name] else null
            val target = existing ?: DocumentsContract.createDocument(resolver, folderUri(tree), mimeType, name)
                ?: error("Could not create $name")
            try {
                resolver.openOutputStream(target, "wt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: error("Could not open output stream for $name")
            } catch (failure: Exception) {
                if (existing == null) runCatching { DocumentsContract.deleteDocument(resolver, target) }
                throw failure
            }
        }.isSuccess
    }

    /** Deletes the document at [documentUri]. */
    suspend fun delete(documentUri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching { DocumentsContract.deleteDocument(resolver, documentUri) }.getOrDefault(false)
    }

    /** A picked tree is ".../tree/<id>"; a folder inside it is ".../tree/<id>/document/<id>". */
    private fun folderId(folder: Uri): String {
        val parts = folder.pathSegments
        val isInside = parts.size >= 4 && parts[2] == "document"
        return if (isInside) DocumentsContract.getDocumentId(folder) else DocumentsContract.getTreeDocumentId(folder)
    }

    private fun folderUri(folder: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(folder, folderId(folder))

    private fun listChildrenSync(folder: Uri): Map<String, Uri> = listDocuments(folder).associate { it.name to it.uri }

    private class Child(val name: String, val uri: Uri, val mimeType: String?)

    private fun listDocuments(folder: Uri): List<Child> {
        val list = DocumentsContract.buildChildDocumentsUriUsingTree(folder, folderId(folder))
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val out = ArrayList<Child>()
        resolver.query(list, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                out += Child(name, DocumentsContract.buildDocumentUriUsingTree(folder, id), c.getString(2))
            }
        }
        return out
    }
}
