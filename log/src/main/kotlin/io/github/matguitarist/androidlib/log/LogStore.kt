package io.github.matguitarist.androidlib.log

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Thread-safe in-memory ring buffer with optional size-rotated file persistence (`app.log` + `app.prev.log`)
 * and optional Logcat mirroring. Logs survive app restarts and crashes without external analytics.
 *
 * Files are read and written on a thread of their own, so logging from the main thread never waits for the disk.
 * Earlier entries join [entries] a moment after the store is made; [flush] waits for them, and for pending writes.
 */
class LogStore(
    private val directory: File? = null,
    private val capacity: Int = DEFAULT_CAPACITY,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
    private val logcatTag: String? = null,
) {
    // All of these are guarded by [lock].
    private val lock = Any()
    private val buffer = ArrayDeque<LogEntry>(capacity.coerceAtMost(256))
    private val unwritten = ArrayList<LogEntry>()
    private var isWriteQueued = false
    private var deletesFiles = false
    private var isLoading = directory != null

    /** Ids up to [capacity] are kept for the entries read back from disk, so they sort before this run's. */
    private var nextId = if (directory != null) capacity + 1L else 1L

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())

    /** Snapshot of buffered entries, oldest first. */
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    /** One thread, which ends by itself after a quiet moment. */
    private val disk: ThreadPoolExecutor? = directory?.let {
        ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue()) { task ->
            Thread(task, "LogStore").apply { isDaemon = true }
        }.apply { allowCoreThreadTimeOut(true) }
    }

    init {
        disk?.execute { runCatching { loadFromDisk() } }
    }

    fun d(tag: String, message: String) = log(LogLevel.Debug, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.Info, tag, message)
    fun w(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.Warn, tag, message, throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.Error, tag, message, throwable)

    fun debug(tag: String, message: String) = d(tag, message)
    fun info(tag: String, message: String) = i(tag, message)
    fun warn(tag: String, message: String, throwable: Throwable? = null) = w(tag, message, throwable)
    fun error(tag: String, message: String, throwable: Throwable? = null) = e(tag, message, throwable)

    fun log(level: LogLevel, tag: String, message: String, throwable: Throwable? = null) {
        val text = if (throwable == null) message else "$message | ${summarize(throwable)}"
        val entry = LogEntry(timestampMillis = clock(), level = level, tag = tag.ifBlank { "App" }, message = text)
        add(listOf(entry))
        if (!logcatTag.isNullOrBlank()) mirrorToLogcat(logcatTag, entry)
    }

    /** Adds [earlier] entries as they are, with this store's ids: what was logged before the store existed. */
    internal fun add(earlier: List<LogEntry>) {
        if (earlier.isEmpty()) return
        synchronized(lock) {
            for (entry in earlier) {
                val numbered = entry.copy(id = nextId++)
                if (buffer.size >= capacity) buffer.removeFirst()
                buffer.addLast(numbered)
                if (disk != null) unwritten += numbered
            }
            _entries.value = buffer.toList()
            queueWrite()
        }
    }

    fun clear() {
        synchronized(lock) {
            isLoading = false
            buffer.clear()
            unwritten.clear()
            _entries.value = emptyList()
            deletesFiles = true
            queueWrite()
        }
    }

    /** Waits until earlier entries are read and everything logged so far is in the file. False after [timeoutMs]. */
    fun flush(timeoutMs: Long = 2_000): Boolean {
        val disk = disk ?: return true
        return runCatching { disk.submit {}.get(timeoutMs, TimeUnit.MILLISECONDS) }.isSuccess
    }

    /** Plain-text export of buffered entries at or above [minLevel]. */
    fun exportText(minLevel: LogLevel = LogLevel.Debug): String =
        formatEntries(_entries.value.filter { it.level >= minLevel })

    /**
     * Installs an uncaught-exception handler that records crashes, and waits for them to reach the file, before
     * chaining to whatever handler was previously registered.
     */
    fun installCrashHandler(tag: String = "Crash") {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                e(tag, "Uncaught on ${thread.name}", throwable)
                flush()
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    // region Files, on the disk thread

    private fun loadFromDisk() {
        // Only the last lines are parsed: two full files hold several times what the buffer keeps.
        val lines = ArrayDeque<String>()
        for (name in listOf(PREVIOUS_FILE, CURRENT_FILE)) {
            val file = File(directory, name)
            if (!file.isFile) continue
            runCatching {
                file.forEachLine { line ->
                    if (lines.size >= capacity) lines.removeFirst()
                    lines.addLast(line)
                }
            }
        }
        val parsed = lines.mapNotNull { LogEntry.parse(it) }
        synchronized(lock) {
            if (!isLoading) return // cleared meanwhile
            isLoading = false
            val older = parsed.takeLast((capacity - buffer.size).coerceAtLeast(0))
            buffer.addAll(0, older.mapIndexed { index, entry -> entry.copy(id = index + 1L) })
            _entries.value = buffer.toList()
        }
    }

    /** Call with [lock] held. Logging never fails because a thread couldn't start. */
    private fun queueWrite() {
        val disk = disk ?: return
        if (isWriteQueued) return
        isWriteQueued = runCatching { disk.execute { runCatching { writePending() } } }.isSuccess
    }

    private fun writePending() {
        val batch: List<LogEntry>
        val deletes: Boolean
        synchronized(lock) {
            isWriteQueued = false
            batch = ArrayList(unwritten)
            unwritten.clear()
            deletes = deletesFiles
            deletesFiles = false
        }
        val directory = directory ?: return
        val current = File(directory, CURRENT_FILE)
        val previous = File(directory, PREVIOUS_FILE)
        if (deletes) {
            current.delete()
            previous.delete()
        }
        if (batch.isEmpty()) return
        directory.mkdirs()
        var size = current.length()
        var out: OutputStream? = null
        try {
            for (entry in batch) {
                if (size >= maxFileBytes) {
                    out?.close()
                    out = null
                    previous.delete()
                    current.renameTo(previous)
                    size = 0
                }
                val line = (entry.format() + "\n").toByteArray()
                val open = out ?: FileOutputStream(current, true).buffered().also { out = it }
                open.write(line)
                size += line.size
            }
        } finally {
            out?.close()
        }
    }

    // endregion

    private fun mirrorToLogcat(tag: String, entry: LogEntry) {
        runCatching {
            val text = "${entry.tag}: ${entry.message}"
            when (entry.level) {
                LogLevel.Debug -> Log.d(tag, text)
                LogLevel.Info -> Log.i(tag, text)
                LogLevel.Warn -> Log.w(tag, text)
                LogLevel.Error -> Log.e(tag, text)
            }
        }
    }

    companion object {
        const val DEFAULT_CAPACITY = 1000
        const val DEFAULT_MAX_FILE_BYTES = 256L * 1024L
        const val CURRENT_FILE = "app.log"
        const val PREVIOUS_FILE = "app.prev.log"
        private const val TOP_LINES = 6
        private const val MAX_CAUSES = 3

        fun formatEntries(entries: List<LogEntry>): String =
            entries.joinToString("\n") { it.format() }

        /** The top of the stack trace, then each cause with where it was thrown: the last one is often the real one. */
        internal fun summarize(throwable: Throwable): String {
            val trace = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString().trim().lines().map { it.trim() }
            val causes = trace.indices.filter { it >= TOP_LINES && trace[it].startsWith("Caused by:") }.takeLast(MAX_CAUSES)
            return (trace.take(TOP_LINES) + causes.flatMap { trace.subList(it, minOf(it + 2, trace.size)) }).joinToString(" <- ")
        }
    }
}
