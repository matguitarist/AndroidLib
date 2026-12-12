package io.github.matguitarist.androidlib.log

import android.content.Context
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Process-wide logger backed by a [LogStore] in `filesDir/logs`.
 * Safe to call before [init] (uses an in-memory store until initialized).
 */
object AppLog {
    @Volatile
    private var store: LogStore = LogStore()

    val entries: StateFlow<List<LogEntry>> get() = store.entries

    /**
     * Initializes file-backed logging under [context].filesDir/logs.
     * Pass [logcatTag] to mirror every entry to Android Logcat as well.
     */
    fun init(
        context: Context,
        installCrashHandler: Boolean = true,
        logcatTag: String? = null,
    ): LogStore {
        val dir = File(context.applicationContext.filesDir, "logs")
        val next = LogStore(directory = dir, logcatTag = logcatTag)
        if (installCrashHandler) next.installCrashHandler()
        store = next
        return next
    }

    fun currentStore(): LogStore = store

    fun d(tag: String, message: String) = store.d(tag, message)
    fun i(tag: String, message: String) = store.i(tag, message)
    fun w(tag: String, message: String, throwable: Throwable? = null) = store.w(tag, message, throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) = store.e(tag, message, throwable)
    fun clear() = store.clear()
}
