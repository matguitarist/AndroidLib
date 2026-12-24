package io.github.matguitarist.androidlib.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.ZoneId

class LogStoreTest {
    @Test
    fun ringBufferDropsOldestWhenFull() {
        var now = 1_700_000_000_000L
        val store = LogStore(capacity = 3, clock = { now++ })
        store.d("Tag", "one")
        store.i("Tag", "two")
        store.w("Tag", "three")
        store.e("Tag", "four")
        assertEquals(listOf("two", "three", "four"), store.entries.value.map { it.message })
        assertEquals(listOf(LogLevel.Info, LogLevel.Warn, LogLevel.Error), store.entries.value.map { it.level })
    }

    @Test
    fun entryRoundTripsFormatAndParse() {
        val zone = ZoneId.of("UTC")
        val entry = LogEntry(1_700_000_000_123L, LogLevel.Warn, "Backup", "line 1\nline 2")
        val line = entry.format(zone)
        val parsed = LogEntry.parse(line, zone)
        assertNotNull(parsed)
        assertEquals(entry.timestampMillis, parsed!!.timestampMillis)
        assertEquals(LogLevel.Warn, parsed.level)
        assertEquals("Backup", parsed.tag)
        assertEquals("line 1 line 2", parsed.message)
    }

    @Test
    fun persistsRotatesAndReloadsFromDisk() {
        val dir = Files.createTempDirectory("androidlib-log-test").toFile()
        try {
            var now = 1_700_000_000_000L
            val first = LogStore(directory = dir, capacity = 10, maxFileBytes = 120, clock = { now += 1000; now })
            repeat(6) { i -> first.i("Sync", "entry-$i with some text to trigger rotation") }
            assertTrue(first.flush())

            assertTrue(dir.resolve(LogStore.CURRENT_FILE).isFile)
            assertTrue(dir.resolve(LogStore.PREVIOUS_FILE).isFile)

            val reloaded = LogStore(directory = dir, capacity = 10, maxFileBytes = 120)
            assertTrue(reloaded.flush())
            assertTrue(reloaded.entries.value.isNotEmpty())
            assertEquals("entry-5 with some text to trigger rotation", reloaded.entries.value.last().message)

            reloaded.clear()
            assertTrue(reloaded.flush())
            assertTrue(reloaded.entries.value.isEmpty())
            assertTrue(!dir.resolve(LogStore.CURRENT_FILE).exists())
            assertTrue(!dir.resolve(LogStore.PREVIOUS_FILE).exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun inTemporaryFolder(body: (java.io.File) -> Unit) {
        val dir = Files.createTempDirectory("androidlib-log-test").toFile()
        try { body(dir) } finally { dir.deleteRecursively() }
    }

    @Test
    fun earlierRunsSortBeforeThisOneAndKeepWithinCapacity() = inTemporaryFolder { dir ->
        val first = LogStore(directory = dir, capacity = 4)
        repeat(4) { first.i("App", "old-$it") }
        first.flush()
        val second = LogStore(directory = dir, capacity = 4)
        second.i("App", "new")
        second.flush()
        assertEquals(listOf("old-1", "old-2", "old-3", "new"), second.entries.value.map { it.message })
        val ids = second.entries.value.map { it.id }
        assertEquals(ids.sorted().distinct(), ids)
    }

    @Test
    fun whatIsLoggedRightAfterClearIsKept() = inTemporaryFolder { dir ->
        val store = LogStore(directory = dir)
        repeat(50) { store.i("App", "before-$it") }
        store.clear()
        store.i("App", "after")
        store.flush()
        assertEquals(listOf("after"), LogStore(directory = dir).also { it.flush() }.entries.value.map { it.message })
    }

    @Test
    fun manyThreadsLoseNothing() = inTemporaryFolder { dir ->
        val store = LogStore(directory = dir, capacity = 5000)
        val threads = List(8) { t -> Thread { repeat(500) { store.i("T$t", "m$it") } }.apply { start() } }
        threads.forEach { it.join() }
        store.flush()
        val inMemory = store.entries.value.map { it.tag + it.message }
        assertEquals(4000, inMemory.toSet().size)
        val reloaded = LogStore(directory = dir, capacity = 5000).also { it.flush() }
        assertEquals(inMemory, reloaded.entries.value.map { it.tag + it.message })
    }

    @Test
    fun tagsWithColonsAndOddLineBreaksSurviveTheFile() {
        val zone = ZoneId.of("UTC")
        val lineSeparator = 0x2028.toChar()
        val entry = LogEntry(1_700_000_000_123L, LogLevel.Info, "http://host:80", "a${lineSeparator}b: c")
        val parsed = LogEntry.parse(entry.format(zone), zone)!!
        assertEquals("http://host:80", parsed.tag)
        assertEquals("a b: c", parsed.message)
    }

    @Test
    fun theCauseOfACrashIsKept() {
        val error = IllegalStateException("Unable to start", RuntimeException("middle", java.io.IOException("disk is full")))
        val summary = LogStore.summarize(error)
        assertTrue(summary, summary.startsWith("java.lang.IllegalStateException: Unable to start"))
        assertTrue(summary, summary.contains("Caused by: java.io.IOException: disk is full <- "))
    }

    @Test
    fun aHugeReportKeepsItsNewestEntriesWithinTheLimit() {
        val entries = List(400) { LogEntry(1_700_000_000_000L + it, LogLevel.Error, "Crash", "n$it " + "x".repeat(2_000)) }
        val report = DiagnosticReport.build("App", "1", 1, entries, deviceInfo = "test")
        assertTrue(report.length <= 100_100)
        assertTrue(report.contains("n399 "))
        assertTrue(report.contains("earlier entries left out"))
        val one = DiagnosticReport.build("App", "1", 1, listOf(entries[0].copy(message = "y".repeat(500_000))), deviceInfo = "test")
        assertTrue(one.length <= 100_100 && one.contains("yyy"))
    }

    @Test
    fun diagnosticReportIncludesHeaderExtraAndEntries() {
        val entries = listOf(
            LogEntry(1_700_000_000_000L, LogLevel.Info, "Home", "Started"),
            LogEntry(1_700_000_001_000L, LogLevel.Error, "Sync", "Timeout"),
        )
        val report = DiagnosticReport.build(
            appName = "Orchard",
            versionName = "1.0.4",
            versionCode = 6,
            entries = entries,
            extra = mapOf("Home role" to "yes"),
            deviceInfo = "Android 17 (API 37) · Google Pixel 10 Pro XL",
        )
        assertTrue(report.contains("Orchard 1.0.4 (6)"))
        assertTrue(report.contains("Android 17 (API 37) · Google Pixel 10 Pro XL"))
        assertTrue(report.contains("Home role: yes"))
        assertTrue(report.contains("I/Home: Started"))
        assertTrue(report.contains("E/Sync: Timeout"))
    }
}
