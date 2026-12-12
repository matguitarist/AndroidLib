package io.github.matguitarist.androidlib.shell

import android.content.Context
import android.net.Uri

/** A Storage Access Framework folder chosen through Android's folder picker for periodic JSON backups. */
class BackupFolder(context: Context, private val policy: AutoBackup) {
    private val saf = SafFolder(context)

    /** Keeps access to [tree] across restarts and updates. */
    fun keep(tree: Uri) = saf.keep(tree)

    fun release(tree: Uri) = saf.release(tree)

    /** The folder's display name, or null when it's gone or access was lost. */
    suspend fun name(tree: Uri): String? = saf.displayName(tree)

    /** Writes [text] as [name] in [tree] (replacing a copy made the same day), then prunes the oldest copies. */
    suspend fun save(tree: Uri, name: String, text: String): Boolean {
        if (!saf.writeText(tree, name, text, mimeType = "application/json", replaceExisting = true)) {
            return false
        }
        val now = saf.children(tree)
        for (old in policy.toDelete(now.keys)) {
            now[old]?.let { saf.delete(it) }
        }
        return true
    }
}
