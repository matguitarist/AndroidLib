package io.github.matguitarist.androidlib.store

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Writes the file whole or not at all: into a hidden file beside it, down to the disk, then in its place. A phone that
 * turns off midway leaves the old file as it was. Makes the folder when it's missing. One writer per file at a time.
 */
fun File.writeAtomically(write: (OutputStream) -> Unit) {
    val folder = absoluteFile.parentFile ?: throw IOException("No folder for $path")
    folder.mkdirs()
    val part = File(folder, ".$name.part")
    try {
        FileOutputStream(part).use { out ->
            write(out)
            out.flush()
            out.fd.sync() // without it, the new name can reach the disk before the bytes do
        }
        if (!part.renameTo(this)) throw IOException("Can't replace $path")
    } finally {
        part.delete()
    }
}

fun File.writeAtomically(bytes: ByteArray) = writeAtomically { it.write(bytes) }

fun File.writeTextAtomically(text: String) = writeAtomically(text.toByteArray(Charsets.UTF_8))
