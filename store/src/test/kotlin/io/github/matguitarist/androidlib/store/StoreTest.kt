package io.github.matguitarist.androidlib.store

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class StoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun aFailedWriteLeavesTheOldFileAndNothingElse() {
        val file = File(tmp.root, "new folder/library.json")
        file.writeTextAtomically("old")
        assertThrows(IOException::class.java) {
            file.writeAtomically { it.write("ne".toByteArray()); throw IOException("disk full") }
        }
        assertEquals("old", file.readText())
        assertEquals(listOf("library.json"), file.parentFile!!.list()!!.toList())
        file.writeTextAtomically("new")
        assertEquals("new", file.readText())
    }

    @Test
    fun secretsInMemory() {
        val secrets: Secrets = InMemorySecrets()
        assertNull(secrets.string("token"))
        secrets.set("token", "abc")
        assertTrue("token" in secrets)
        assertEquals("abc", secrets.string("token"))
        assertArrayEquals("abc".toByteArray(), secrets.read("token"))
        secrets.set("token", "  ")
        assertFalse("token" in secrets)
    }
}
