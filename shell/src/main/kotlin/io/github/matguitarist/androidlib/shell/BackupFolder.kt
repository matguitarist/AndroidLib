package io.github.matguitarist.androidlib.shell

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A Storage Access Framework folder chosen through Android's folder picker for periodic JSON backups. */
class BackupFolder(private val context: Context, private val policy: AutoBackup) {
    private val resolver get() = context.contentResolver

    /** Keeps access to [tree] across restarts and updates. */
    fun keep(tree: Uri) = resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

    fun release(tree: Uri) {
        runCatching { resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
    }

    /** The folder's display name, or null when it's gone or access was lost. */
    suspend fun name(tree: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            resolver.query(folder(tree), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    /** Writes [text] as [name] in [tree] (replacing a copy made the same day), then prunes the oldest copies. */
    suspend fun save(tree: Uri, name: String, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val target = children(tree)[name] ?: DocumentsContract.createDocument(resolver, folder(tree), "application/json", name)!!
            resolver.openOutputStream(target, "wt")!!.use { it.write(text.toByteArray()) }
            val now = children(tree)
            for (old in policy.toDelete(now.keys)) now[old]?.let { DocumentsContract.deleteDocument(resolver, it) }
        }.isSuccess
    }

    private fun folder(tree: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun children(tree: Uri): Map<String, Uri> {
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
