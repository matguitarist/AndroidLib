package io.github.matguitarist.androidlib.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal fun open(url: String, options: DownloadOptions, headers: Map<String, String> = emptyMap()): HttpURLConnection {
    // "file:" and others open connections that aren't HTTP's.
    if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) {
        throw MalformedURLException("Not a web address: $url")
    }
    return (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = options.connectTimeoutMs
        readTimeout = options.readTimeoutMs
        useCaches = false
        setRequestProperty("User-Agent", options.userAgent)
        for ((name, value) in options.headers + headers) setRequestProperty(name, value)
    }
}

/** Runs blocking [body] and hangs up when the coroutine is cancelled, which is the only way to end a read midway. */
internal suspend fun <T> HttpURLConnection.use(body: () -> T): T {
    val connection = this
    try {
        return coroutineScope {
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { connection.disconnect() }
            }
            try { body() } finally { watcher.cancel() }
        }
    } catch (error: IOException) {
        currentCoroutineContext().ensureActive() // hung up on by the cancellation: that's no failure
        throw error
    }
}

/** The failure that [status] and [header] describe. */
internal fun httpFailure(url: String, status: Int, now: Long = System.currentTimeMillis(), header: (String) -> String?): DownloadException {
    val retryAfter = header("Retry-After")?.trim()
    val reset = header("X-RateLimit-Reset")?.trim()?.toLongOrNull()?.takeIf { header("X-RateLimit-Remaining")?.trim() == "0" }
    val until = when {
        retryAfter == null -> reset?.times(1_000)
        retryAfter.toLongOrNull() != null -> now + retryAfter.toLong().coerceAtLeast(0) * 1_000
        else -> runCatching { ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
    }
    val isLimit = status == 429 || (status == 403 && until != null)
    return if (isLimit) DownloadException.RateLimited(status, until) else DownloadException.Http(status, url)
}

/** How long to wait before trying again after [error], or null when another try can't help. */
internal fun retryDelay(error: IOException, attempt: Int, policy: RetryPolicy, now: Long = System.currentTimeMillis()): Long? {
    if (attempt >= policy.attempts) return null
    val pause = (policy.delayMs shl (attempt - 1).coerceAtMost(20)).coerceIn(0, policy.maxDelayMs)
    return when (error) {
        is DownloadException.Http -> pause.takeIf { error.status == 408 || error.status >= 500 }
        is DownloadException.RateLimited -> {
            val until = error.untilMillis ?: return pause
            (until - now).coerceAtLeast(pause).takeIf { it <= policy.maxRetryAfterMs }
        }
        is DownloadException, is MalformedURLException -> null
        else -> pause // offline, a dropped connection, a timeout
    }
}

internal suspend fun <T> retrying(policy: RetryPolicy, body: suspend () -> T): T {
    var attempt = 1
    while (true) {
        try {
            return body()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            delay(retryDelay(error, attempt, policy) ?: throw error)
            attempt++
        }
    }
}
