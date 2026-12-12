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

            assertTrue(dir.resolve(LogStore.CURRENT_FILE).isFile)
            assertTrue(dir.resolve(LogStore.PREVIOUS_FILE).isFile)

            val reloaded = LogStore(directory = dir, capacity = 10, maxFileBytes = 120)
            assertTrue(reloaded.entries.value.isNotEmpty())
            assertEquals("entry-5 with some text to trigger rotation", reloaded.entries.value.last().message)

            reloaded.clear()
            assertTrue(reloaded.entries.value.isEmpty())
            assertTrue(!dir.resolve(LogStore.CURRENT_FILE).exists())
            assertTrue(!dir.resolve(LogStore.PREVIOUS_FILE).exists())
        } finally {
            dir.deleteRecursively()
        }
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
