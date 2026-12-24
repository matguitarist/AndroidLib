package io.github.matguitarist.androidlib.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Downloads over HTTP(S) with progress, retries, and a checked result: the counterpart of DownloadKit.
 *
 * A file streams to a hidden part file beside its destination and is hashed on the way. It appears only when every
 * byte is in and the SHA-256 matches. A dropped connection goes on from where it stopped. Cancelling hangs up at once.
 */
object Download {
    private val running = ConcurrentHashMap.newKeySet<String>()

    /**
     * Downloads [url] to [destination], replacing what's there. With [sha256] (hex, "sha256:" allowed in front), a file
     * already there with that hash is kept and nothing is downloaded.
     *
     * [onProgress] is called off the main thread, at most ten times a second and once at the end.
     */
    suspend fun file(
        url: String,
        destination: File,
        sha256: String? = null,
        options: DownloadOptions = DownloadOptions(),
        onProgress: (DownloadProgress) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val expected = sha256?.let { requireNotNull(Sha256.normalized(it)) { "Not a SHA-256: $it" } }
        val target = destination.absoluteFile
        check(running.add(target.path)) { "Already downloading to $target" }
        val part = File(target.parentFile, ".${target.name}.part")
        try {
            if (expected != null && target.isFile && Sha256.of(target) == expected) return@withContext destination
            target.parentFile?.mkdirs()
            val transfer = Transfer(url, part, options, onProgress)
            retrying(options.retry) { transfer.run() }
            val actual = transfer.sha256()
            if (expected != null && actual != expected) throw DownloadException.ChecksumMismatch(expected, actual)
            if (!part.renameTo(target)) throw DownloadException.Storage(IOException("Can't replace $target"))
            destination
        } finally {
            part.delete()
            running.remove(target.path)
        }
    }

    /** A small answer, such as an API's JSON, as text. More than [maxBytes] is a [DownloadException.BadResponse]. */
    suspend fun text(url: String, options: DownloadOptions = DownloadOptions(), maxBytes: Int = 8 * 1024 * 1024): String =
        response(url, options, maxBytes).body

    internal class Response(val body: String, val link: String?)

    internal suspend fun response(url: String, options: DownloadOptions, maxBytes: Int = 8 * 1024 * 1024): Response =
        withContext(Dispatchers.IO) {
            retrying(options.retry) {
                val connection = open(url, options)
                connection.use {
                    val status = connection.responseCode
                    if (status !in 200..299) throw httpFailure(url, status) { connection.getHeaderField(it) }
                    val bytes = ByteArrayOutputStream()
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            bytes.write(buffer, 0, read)
                            if (bytes.size() > maxBytes) throw DownloadException.BadResponse(url)
                        }
                    }
                    Response(bytes.toString("UTF-8"), connection.getHeaderField("Link"))
                }
            }
        }
}

/** One download, over as many connections as it takes. */
private class Transfer(
    private val url: String,
    private val part: File,
    private val options: DownloadOptions,
    private val onProgress: (DownloadProgress) -> Unit,
) {
    private var digest = MessageDigest.getInstance("SHA-256")
    private var received = 0L
    private var total: Long? = null

    /** What tells this version of the file from the next, so two are never joined. */
    private var validator: String? = null
    private var toldAt = 0L

    fun sha256(): String = Sha256.hex(digest.digest())

    suspend fun run() {
        val resumesAt = received.takeIf { it > 0 && validator != null } ?: 0L
        if (resumesAt == 0L) restart()
        val headers = buildMap {
            put("Accept-Encoding", "identity") // the size and the ranges are the file's own
            if (resumesAt > 0) {
                put("Range", "bytes=$resumesAt-")
                put("If-Range", validator!!)
            }
        }
        val connection = open(url, options, headers)
        connection.use { receive(connection) }
    }

    private fun restart() {
        digest = MessageDigest.getInstance("SHA-256")
        received = 0
        total = null
        validator = null
        part.delete()
    }

    private fun receive(connection: HttpURLConnection) {
        val status = connection.responseCode
        if (status == 416 || (status == 206 && rangeStart(connection) != received)) {
            restart()
            throw IOException("The server can't go on from there") // the next try starts over
        }
        if (status !in 200..299) throw httpFailure(url, status) { connection.getHeaderField(it) }
        if (status != 206) {
            // The whole file, asked for or not: the server has no ranges, or a new version.
            restart()
            total = connection.contentLengthLong.takeIf { it >= 0 }
            // A weak ETag doesn't promise the same bytes.
            validator = connection.getHeaderField("ETag")?.takeUnless { it.startsWith("W/") } ?: connection.getHeaderField("Last-Modified")
        }
        connection.inputStream.use { input ->
            storing { FileOutputStream(part, true) }.use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    storing { out.write(buffer, 0, read) }
                    digest.update(buffer, 0, read)
                    received += read
                    tell(isLast = false)
                }
                storing { out.fd.sync() }
            }
        }
        val expected = total
        if (expected != null && received < expected) throw EOFException("Got $received of $expected bytes")
        tell(isLast = true)
    }

    private fun rangeStart(connection: HttpURLConnection): Long? =
        connection.getHeaderField("Content-Range")?.substringAfter("bytes ", "")?.substringBefore('-')?.trim()?.toLongOrNull()

    private fun tell(isLast: Boolean) {
        val now = System.nanoTime() / 1_000_000
        if (!isLast && now - toldAt < 100) return
        toldAt = now
        onProgress(DownloadProgress(received, total))
    }

    private inline fun <T> storing(body: () -> T): T = try {
        body()
    } catch (error: IOException) {
        throw DownloadException.Storage(error)
    }
}
