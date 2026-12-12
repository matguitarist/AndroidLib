package io.github.matguitarist.androidlib.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogFilterTest {
    private fun entry(
        id: Long,
        level: LogLevel,
        tag: String,
        message: String,
        ts: Long = 1_700_000_000_000L + id * 1000L,
    ) = LogEntry(timestampMillis = ts, level = level, tag = tag, message = message, id = id)

    @Test
    fun filtersByLevelSourceAndAccentInsensitiveQuery() {
        val entries = listOf(
            entry(1, LogLevel.Info, "DNS", "Resolved réseautage.local"),
            entry(2, LogLevel.Warn, "WiFi", "Throttled scan"),
            entry(3, LogLevel.Error, "Ping", "Timeout"),
        )
        val byLevel = LogFilter(levels = setOf(LogLevel.Error)).apply(entries)
        assertEquals(listOf(3L), byLevel.map { it.id })

        val bySource = LogFilter(source = "WiFi").apply(entries)
        assertEquals(listOf(2L), bySource.map { it.id })

        val byQuery = LogFilter(query = "reseautage").apply(entries)
        assertEquals(listOf(1L), byQuery.map { it.id })
    }

    @Test
    fun collapsesConsecutiveRepeatsOnly() {
        val entries = listOf(
            entry(1, LogLevel.Warn, "Ping", "Timeout", ts = 1000L),
            entry(2, LogLevel.Warn, "Ping", "Timeout", ts = 2000L),
            entry(3, LogLevel.Info, "Ping", "OK", ts = 3000L),
            entry(4, LogLevel.Warn, "Ping", "Timeout", ts = 4000L),
        )
        val folded = LogFilter(collapseRepeats = true).apply(entries)
        assertEquals(3, folded.size)
        assertEquals(2, folded[0].repeats)
        assertEquals(2000L, folded[0].timestampMillis)
        assertEquals(1, folded[1].repeats)
        assertEquals(1, folded[2].repeats)
        assertTrue(folded[0].format().endsWith("(×2)"))
    }

    @Test
    fun buildsSummaryWithProblemSourcesOrderedBySeverityThenCount() {
        val entries = listOf(
            entry(1, LogLevel.Warn, "WiFi", "Cached"),
            entry(2, LogLevel.Warn, "WiFi", "Cached"),
            entry(3, LogLevel.Error, "DNS", "Refused"),
            entry(4, LogLevel.Info, "Ping", "Reply"),
        )
        val summary = LogSummary.from(entries)
        assertEquals(1, summary.counts[LogLevel.Error])
        assertEquals(2, summary.counts[LogLevel.Warn])
        assertEquals(1, summary.counts[LogLevel.Info])
        assertEquals(0, summary.counts[LogLevel.Debug])
        assertEquals(listOf("DNS", "WiFi"), summary.problems.map { it.source })
        assertEquals(LogLevel.Error, summary.problems[0].worst)
    }

    @Test
    fun clearMarkHidesEntriesUpToLastId() {
        val entries = listOf(
            entry(1, LogLevel.Info, "App", "a"),
            entry(2, LogLevel.Info, "App", "b"),
            entry(3, LogLevel.Info, "App", "c"),
        )
        val mark = ClearMark(lastId = 2L)
        assertEquals(2, mark.hiddenCount(entries))
        assertEquals(listOf(3L), mark.apply(entries).map { it.id })
    }

    @Test
    fun narrowsAndResetPreserveCollapseRepeats() {
        val filter = LogFilter(source = "Ping", collapseRepeats = true)
        assertTrue(filter.narrows())
        val reset = filter.reset()
        assertFalse(reset.narrows())
        assertTrue(reset.collapseRepeats)
    }
}
