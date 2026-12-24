package io.github.matguitarist.androidlib.shell

import java.text.Normalizer

/**
 * Accent- and case-insensitive prefix/word/initials search and A–Z sectioning.
 * A query matches a label when, ignoring case and diacritics, it starts the label,
 * starts any word in it, or starts its initials ("gm" finds "Google Maps").
 */
object TextSearch {
    private val marks = Regex("\\p{Mn}+")
    private val separators = Regex("[\\s\\p{Punct}]+")

    /** Lowercase without accents, and with ligatures spelled out: "Œuvre" is "oeuvre". */
    fun normalize(text: String): String =
        marks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()
            .replace("œ", "oe").replace("æ", "ae").trim()

    fun matches(label: String, query: String): Boolean {
        val q = normalize(query)
        if (q.isEmpty()) return true
        val l = normalize(label)
        if (l.startsWith(q)) return true
        val words = l.split(separators).filter { it.isNotEmpty() }
        if (words.any { it.startsWith(q) }) return true
        val compact = q.replace(separators, "")
        return compact.length > 1 && words.joinToString("") { it.take(1) }.startsWith(compact)
    }

    /** The index letter for [label]: A to Z without accents, "#" for anything else. */
    fun sectionOf(label: String): String {
        val first = normalize(label).firstOrNull() ?: return OTHER
        return if (first in 'a'..'z') first.uppercase() else OTHER
    }

    const val OTHER = "#"
    val INDEX: List<String> = ('A'..'Z').map { it.toString() } + OTHER
}
