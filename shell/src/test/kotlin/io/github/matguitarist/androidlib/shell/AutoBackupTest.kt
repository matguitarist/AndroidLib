package io.github.matguitarist.androidlib.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AutoBackupTest {
    private val policy = AutoBackup("Orchard")
    private val day = LocalDate.of(2026, 11, 21)

    @Test fun dueFirstTimeAndAfterSevenDays() {
        assertTrue(policy.due(null, day))
        assertFalse(policy.due(day, day.plusDays(6)))
        assertTrue(policy.due(day, day.plusDays(7)))
    }

    @Test fun keepsNewestFourAndLeavesOtherFilesAlone() {
        val files = listOf(
            "Orchard layout 2026-10-01.json",
            "Disposition Orchard 2026-10-15.json",
            "Orchard layout 2026-11-01.json",
            "Orchard layout 2026-11-08.json",
            "Orchard layout 2026-11-15.json",
            "Orchard layout 2026-11-21.json",
            "notes.txt",
            "OtherApp 2026-11-21.json",
        )
        assertNull(policy.dateOf("notes.txt"))
        assertNull(policy.dateOf("OtherApp 2026-11-21.json"))
        assertEquals(
            listOf("Disposition Orchard 2026-10-15.json", "Orchard layout 2026-10-01.json"),
            policy.toDelete(files),
        )
    }
}
