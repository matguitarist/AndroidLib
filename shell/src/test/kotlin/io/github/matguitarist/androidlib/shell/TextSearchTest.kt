package io.github.matguitarist.androidlib.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSearchTest {
    @Test
    fun matchesPrefixWordStartAndInitialsWithoutAccents() {
        assertTrue(TextSearch.matches("Écouteurs", "ecou"))
        assertTrue(TextSearch.matches("Google Maps", "map"))
        assertTrue(TextSearch.matches("Google Maps", "gm"))
        assertTrue(TextSearch.matches("Anything", "   "))
        assertFalse(TextSearch.matches("Google Maps", "ap"))
        assertFalse(TextSearch.matches("Chrome", "c2"))
    }

    @Test
    fun spellsOutLigatures() {
        assertTrue(TextSearch.matches("Œuvres complètes", "oeuv"))
        assertTrue(TextSearch.matches("Boeuf", "bœuf"))
        assertEquals("O", TextSearch.sectionOf("Œuvre"))
    }

    @Test
    fun sectionOfStripsAccentsAndFallsBackToHash() {
        assertEquals("E", TextSearch.sectionOf("Écouteurs"))
        assertEquals("C", TextSearch.sectionOf("  ça"))
        assertEquals("#", TextSearch.sectionOf("1Password"))
        assertEquals("#", TextSearch.sectionOf(""))
    }
}
