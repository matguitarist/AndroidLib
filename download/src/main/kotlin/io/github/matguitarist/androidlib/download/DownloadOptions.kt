package io.github.matguitarist.androidlib.download

import java.io.IOException

/** [total] is null when the server doesn't say. */
data class DownloadProgress(val received: Long, val total: Long?) {
    /** From 0 to 1. */
    val fraction: Float?
        get() = total?.takeIf { it > 0 }?.let { (received.toDouble() / it).coerceIn(0.0, 1.0).toFloat() }
}

/**
 * How often a request is tried, and how long to wait between tries: [delayMs], then twice as long each time, up to
 * [maxDelayMs]. A server that says how long to wait is waited out when that's at most [maxRetryAfterMs].
 */
data class RetryPolicy(
    val attempts: Int,
    val delayMs: Long = 1_000,
    val maxDelayMs: Long = 30_000,
    val maxRetryAfterMs: Long = 60_000,
) {
    companion object {
        val Standard = RetryPolicy(attempts = 4)

        /** Rides out a Wi-Fi drop. */
        val Patient = RetryPolicy(attempts = 9, delayMs = 2_000)

        /** One try: offline is told at once. */
        val None = RetryPolicy(attempts = 1)
    }
}

data class DownloadOptions(
    /** Say which app asks, and its version: "Orchard/1.1 (Android)". Nothing about the person. */
    val userAgent: String = "AndroidLib (Android)",
    val headers: Map<String, String> = emptyMap(),
    val retry: RetryPolicy = RetryPolicy.Standard,
    val connectTimeoutMs: Int = 15_000,
    val readTimeoutMs: Int = 30_000,
)

/** What went wrong, for the app to word. Being offline or timed out stays the plain [IOException] Android throws. */
sealed class DownloadException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class Http(val status: Int, val url: String) : DownloadException("The server answered $status for $url")

    /** Too many requests. [untilMillis] is when to come back, when the server says. */
    class RateLimited(val status: Int, val untilMillis: Long?) : DownloadException("Too many requests ($status)")
    class ChecksumMismatch(val expected: String, val actual: String) : DownloadException("The file has SHA-256 $actual, not $expected")

    /** Not what was asked for: an error page for JSON, or more bytes than allowed. */
    class BadResponse(val url: String, cause: Throwable? = null) : DownloadException("Unexpected answer from $url", cause)

    /** The file couldn't be written: most often, no room left. */
    class Storage(cause: Throwable) : DownloadException("Can't write the file: ${cause.message}", cause)
}
