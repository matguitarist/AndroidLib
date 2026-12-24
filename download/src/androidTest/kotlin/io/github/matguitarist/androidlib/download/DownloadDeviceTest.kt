package io.github.matguitarist.androidlib.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread
import kotlin.random.Random

/** A server that answers as each test says, over real sockets. The same as DownloadTest, on the phone, whose HTTP client is another. */
@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class DownloadDeviceTest {
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val requests = Collections.synchronizedList(ArrayList<Map<String, String>>())
    private var answer: (Socket, Map<String, String>, Int) -> Unit = { _, _, _ -> }
    private val folder = File.createTempFile("download", "").apply { delete(); mkdirs() }
    private val bytes = Random(1).nextBytes(600_000)
    private val url get() = "http://127.0.0.1:${server.localPort}/file"
    private val options = DownloadOptions(retry = RetryPolicy(attempts = 4, delayMs = 10), readTimeoutMs = 5_000)

    @Before
    fun listen() {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching {
                        val reader = socket.getInputStream().bufferedReader()
                        reader.readLine() ?: return@runCatching
                        val headers = generateSequence { reader.readLine()?.ifEmpty { null } }
                            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
                        requests += headers
                        answer(socket, headers, requests.size)
                    }
                    runCatching { socket.close() }
                }
            }
        }
    }

    @After
    fun stop() {
        server.close()
        folder.deleteRecursively()
    }

    private fun Socket.send(status: String, vararg headers: String, body: ByteArray = ByteArray(0), length: Int = body.size) {
        val head = (listOf("HTTP/1.1 $status", "Content-Length: $length", "Connection: close") + headers).joinToString("\r\n") + "\r\n\r\n"
        getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
    }

    private fun leftovers() = folder.list()!!.toList()

    @Test
    fun goesOnFromWhereTheConnectionDropped() = runBlocking {
        answer = { socket, headers, count ->
            if (count == 1) {
                socket.send("200 OK", "ETag: \"one\"", body = bytes.copyOf(250_000), length = bytes.size)
            } else {
                val start = headers.getValue("range").removePrefix("bytes=").removeSuffix("-").toInt()
                socket.send("206 Partial Content", "ETag: \"one\"", "Content-Range: bytes $start-${bytes.size - 1}/${bytes.size}", body = bytes.copyOfRange(start, bytes.size))
            }
        }
        val told = ArrayList<DownloadProgress>()
        val file = Download.file(url, File(folder, "new/a.bin"), sha256 = Sha256.of(bytes), options = options) { told += it }
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(2, requests.size)
        assertEquals("\"one\"", requests[1]["if-range"])
        assertEquals(1f, told.last().fraction)
        assertEquals(listOf("a.bin"), file.parentFile!!.list()!!.toList())
        Download.file(url, file, sha256 = Sha256.of(bytes), options = options)
        assertEquals("a file already there isn't fetched again", 2, requests.size)
    }

    @Test
    fun aFileThatChangedStartsOver() = runBlocking {
        val newer = Random(2).nextBytes(300_000)
        answer = { socket, _, count ->
            if (count == 1) {
                socket.send("200 OK", "ETag: \"one\"", body = bytes.copyOf(100_000), length = bytes.size)
            } else {
                socket.send("200 OK", "ETag: \"two\"", body = newer)
            }
        }
        assertArrayEquals(newer, Download.file(url, File(folder, "a.bin"), options = options).readBytes())
    }

    @Test
    fun aWrongChecksumLeavesTheOldFile() = runBlocking {
        answer = { socket, _, _ -> socket.send("200 OK", body = bytes) }
        val file = File(folder, "a.bin").apply { writeText("old") }
        try {
            Download.file(url, file, sha256 = "0".repeat(64), options = options)
            fail()
        } catch (error: DownloadException.ChecksumMismatch) {
            assertEquals(Sha256.of(bytes), error.actual)
        }
        assertEquals("old", file.readText())
        assertEquals(listOf("a.bin"), leftovers())
        assertEquals(1, requests.size)
    }

    @Test
    fun triesAgainWhenTheServerIsBusyButNotForAMissingFile() = runBlocking {
        answer = { socket, _, count -> if (count < 3) socket.send("503 Busy") else socket.send("200 OK", body = "{}".toByteArray()) }
        assertEquals("{}", Download.text(url, options))
        assertEquals(3, requests.size)
        answer = { socket, _, _ -> socket.send("404 Not Found") }
        try {
            Download.text(url, options)
            fail()
        } catch (error: DownloadException.Http) {
            assertEquals(404, error.status)
        }
        assertEquals(4, requests.size)
        answer = { socket, _, _ -> socket.send("200 OK", body = bytes) }
        try {
            Download.text(url, options, maxBytes = 1_000)
            fail()
        } catch (_: DownloadException.BadResponse) {
        }
    }

    @Test
    fun cancellingHangsUpAtOnce() = runBlocking {
        answer = { socket, _, _ ->
            socket.send("200 OK", body = bytes.copyOf(1_000), length = bytes.size)
            Thread.sleep(30_000)
        }
        val slow = options.copy(readTimeoutMs = 30_000)
        val download = async(Dispatchers.Default) { Download.file(url, File(folder, "a.bin"), options = slow) }
        while (requests.isEmpty()) delay(10)
        delay(200)
        val started = System.nanoTime()
        download.cancelAndJoin()
        val took = (System.nanoTime() - started) / 1_000_000
        assertTrue("took $took ms", took < 2_000)
        assertTrue(runCatching { download.await() }.exceptionOrNull() is CancellationException)
        assertEquals(emptyList<String>(), leftovers())
        // The same place is free again.
        answer = { socket, _, _ -> socket.send("200 OK", body = bytes) }
        assertArrayEquals(bytes, Download.file(url, File(folder, "a.bin"), options = options).readBytes())
    }

    @Test
    fun aTokenStaysWithTheHostItWasMeantFor() = runBlocking {
        answer = { socket, _, count ->
            if (count == 1) socket.send("302 Found", "Location: http://localhost:${server.localPort}/other") else socket.send("200 OK", body = "{}".toByteArray())
        }
        assertEquals("{}", Download.text(url, options.copy(headers = mapOf("Authorization" to "Bearer secret"))))
        assertEquals(listOf("Bearer secret", null), requests.map { it["authorization"] })
    }

    @Test
    fun onlyWebAddresses() = runBlocking {
        for (address in listOf("file:///etc/hosts", "ftp://x/y", "nonsense")) {
            assertTrue(address, runCatching { Download.text(address, options) }.exceptionOrNull() is java.net.MalformedURLException)
        }
        assertFalse(requests.any())
    }
}
