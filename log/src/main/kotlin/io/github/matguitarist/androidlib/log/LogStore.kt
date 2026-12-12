package io.github.matguitarist.androidlib.log

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe in-memory ring buffer with optional size-rotated file persistence (`app.log` + `app.prev.log`)
 * and optional Logcat mirroring. Logs survive app restarts and crashes without external analytics.
 */
class LogStore(
    private val directory: File? = null,
    private val capacity: Int = DEFAULT_CAPACITY,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
    private val logcatTag: String? = null,
) {
    private val lock = Any()
    private val nextId = AtomicLong(1L)
    private val buffer = ArrayDeque<LogEntry>(capacity.coerceAtMost(256))
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())

    /** Snapshot of buffered entries, oldest first. */
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    private val currentFile: File? get() = directory?.let { File(it, CURRENT_FILE) }
    private val previousFile: File? get() = directory?.let { File(it, PREVIOUS_FILE) }

    init {
        if (directory != null) loadFromDisk()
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
        val entry = LogEntry(
            timestampMillis = clock(),
            level = level,
            tag = tag.ifBlank { "App" },
            message = text,
            id = nextId.getAndIncrement(),
        )
        synchronized(lock) {
            if (buffer.size >= capacity) buffer.removeFirst()
            buffer.addLast(entry)
            _entries.value = buffer.toList()
            appendToDisk(entry)
        }
        if (!logcatTag.isNullOrBlank()) mirrorToLogcat(logcatTag, entry)
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
            runCatching {
                currentFile?.delete()
                previousFile?.delete()
            }
        }
    }

    /** Plain-text export of buffered entries at or above [minLevel]. */
    fun exportText(minLevel: LogLevel = LogLevel.Debug): String =
        formatEntries(_entries.value.filter { it.level >= minLevel })

    /**
     * Installs an uncaught-exception handler that records crashes synchronously before chaining
     * to whatever handler was previously registered.
     */
    fun installCrashHandler(tag: String = "Crash") {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                e(tag, "Uncaught on ${thread.name}", throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun loadFromDisk() {
        synchronized(lock) {
            val files = listOfNotNull(previousFile, currentFile).filter { it.isFile }
            for (file in files) {
                runCatching {
                    file.forEachLine { line ->
                        val parsed = LogEntry.parse(line) ?: return@forEachLine
                        val withId = parsed.copy(id = nextId.getAndIncrement())
                        if (buffer.size >= capacity) buffer.removeFirst()
                        buffer.addLast(withId)
                    }
                }
            }
            _entries.value = buffer.toList()
        }
    }

    private fun appendToDisk(entry: LogEntry) {
        val dir = directory ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val current = File(dir, CURRENT_FILE)
            if (current.exists() && current.length() >= maxFileBytes) {
                val prev = File(dir, PREVIOUS_FILE)
                if (prev.exists()) prev.delete()
                current.renameTo(prev)
            }
            current.appendText(entry.format() + "\n")
        }
    }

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

    private fun summarize(throwable: Throwable): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        return sw.toString().lineSequence().take(6).joinToString(" <- ") { it.trim() }
    }

    companion object {
        const val DEFAULT_CAPACITY = 1000
        const val DEFAULT_MAX_FILE_BYTES = 256L * 1024L
        const val CURRENT_FILE = "app.log"
        const val PREVIOUS_FILE = "app.prev.log"

        fun formatEntries(entries: List<LogEntry>): String =
            entries.joinToString("\n") { it.format() }
    }
}
