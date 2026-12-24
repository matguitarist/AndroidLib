package io.github.matguitarist.androidlib.log

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Severity of a [LogEntry], ordered from most verbose to most severe. */
enum class LogLevel(val code: Char) {
    Debug('D'),
    Info('I'),
    Warn('W'),
    Error('E');

    companion object {
        fun fromCode(code: Char): LogLevel? = entries.firstOrNull { it.code == code }
    }
}

/** One structured log line stored in [LogStore] and rendered by [LogViewerScreen]. */
data class LogEntry(
    val timestampMillis: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val id: Long = 0L,
    val repeats: Int = 1,
) {
    /** True for warnings and errors. */
    val isProblem: Boolean
        get() = level == LogLevel.Warn || level == LogLevel.Error

    /** Formats as a single-line plain-text entry suitable for disk and diagnostic reports. */
    fun format(zone: ZoneId = ZoneId.systemDefault()): String {
        val stamp = FORMATTER.format(Instant.ofEpochMilli(timestampMillis).atZone(zone))
        val suffix = if (repeats > 1) " (×$repeats)" else ""
        return "$stamp ${level.code}/${oneLine(tag)}: ${oneLine(message)}$suffix"
    }

    /** Short wall-clock time (HH:mm:ss.SSS) for compact on-screen rows. */
    fun shortTime(zone: ZoneId = ZoneId.systemDefault()): String =
        SHORT_FORMATTER.format(Instant.ofEpochMilli(timestampMillis).atZone(zone))

    companion object {
        private val FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
        private val SHORT_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        private val LINE = Regex("""^(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}) ([DIWE])/(.+?): (.*)$""")

        /** Every character that ends a line for a reader or for [LINE]'s dots. */
        private val LINE_BREAK = Regex("""[\r\n\x{85}\x{2028}\x{2029}]""")

        private fun oneLine(text: String): String = LINE_BREAK.replace(text, " ")

        /** Parses a line produced by [format], or returns null for unrecognized lines. */
        fun parse(line: String, zone: ZoneId = ZoneId.systemDefault()): LogEntry? {
            val match = LINE.matchEntire(line) ?: return null
            val level = LogLevel.fromCode(match.groupValues[2][0]) ?: return null
            val millis = runCatching {
                LocalDateTime.parse(match.groupValues[1], FORMATTER).atZone(zone).toInstant().toEpochMilli()
            }.getOrNull() ?: return null
            return LogEntry(
                timestampMillis = millis,
                level = level,
                tag = match.groupValues[3],
                message = match.groupValues[4],
            )
        }
    }
}
