package io.github.matguitarist.androidlib.download

import java.io.File
import java.security.MessageDigest

object Sha256 {
    private val HEX = Regex("[0-9a-f]{64}")

    fun of(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    /** Reads the whole file: off the main thread. */
    fun of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return hex(digest.digest())
    }

    /** Lowercase hex without a "sha256:" in front, or null when [text] isn't a SHA-256. */
    fun normalized(text: String): String? = text.trim().lowercase().removePrefix("sha256:").trim().takeIf { HEX.matches(it) }

    /**
     * The hash of [name] in a checksums file: "<hash>  <name>", "<hash> *<name>", or "SHA256 (<name>) = <hash>".
     * With [isSidecar] ("app.apk.sha256"), a file that holds only a hash counts too.
     */
    fun find(name: String, text: String, isSidecar: Boolean = false): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (line in lines) {
            if (line.startsWith("SHA256 (") && line.contains(") = ")) {
                if (line.removePrefix("SHA256 (").substringBeforeLast(") = ") == name) return normalized(line.substringAfterLast(") = "))
                continue
            }
            val hash = normalized(line.substringBefore(' ')) ?: continue
            val file = line.substringAfter(' ', "").trim().removePrefix("*").removePrefix("./")
            if (file == name) return hash
        }
        return if (isSidecar && lines.size == 1) normalized(lines[0]) else null
    }

    internal fun hex(digest: ByteArray): String = buildString(digest.size * 2) {
        for (byte in digest) {
            append(Character.forDigit((byte.toInt() shr 4) and 0xF, 16))
            append(Character.forDigit(byte.toInt() and 0xF, 16))
        }
    }
}
