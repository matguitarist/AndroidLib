package io.github.matguitarist.androidlib.download

/** Compares version strings the way release tags are written. The same rules, and the same test cases, as DownloadKit's. */
object ReleaseVersion {
    /** Without a leading "v" or "V": "v1.2.0" is "1.2.0". */
    fun trimmed(tag: String): String {
        val text = tag.trim()
        return if (text.startsWith("v", ignoreCase = true)) text.drop(1) else text
    }

    fun isNewer(candidate: String, than: String): Boolean = compare(candidate, than) > 0

    /**
     * Semantic versions: "0.4.10" is newer than "0.4.9", "0.5.0" newer than "0.5.0-rc.1", "1.2" the same as "1.2.0",
     * "1.2a" newer than "1.0" and distinct from "1.2", and "0.5.0-rc10" newer than "0.5.0-rc2".
     * A leading "v" and build metadata ("+abc") are ignored.
     */
    fun compare(a: String, b: String): Int {
        val x = Parsed(a)
        val y = Parsed(b)
        for (i in 0 until maxOf(x.core.size, y.core.size)) {
            val order = compareCore(x.core.getOrElse(i) { "0" }, y.core.getOrElse(i) { "0" })
            if (order != 0) return order
        }
        // A release outranks its pre-releases.
        if (x.pre.isEmpty() != y.pre.isEmpty()) return if (x.pre.isEmpty()) 1 else -1
        for (i in 0 until maxOf(x.pre.size, y.pre.size)) {
            if (i >= x.pre.size) return -1
            if (i >= y.pre.size) return 1
            val order = compareIdentifier(x.pre[i], y.pre[i])
            if (order != 0) return order
        }
        return 0
    }

    private class Parsed(version: String) {
        private val text = trimmed(version).substringBefore('+')
        val core = text.substringBefore('-').split('.').filter { it.isNotEmpty() }
        val pre = text.substringAfter('-', "").split('.').filter { it.isNotEmpty() }
    }

    private fun isDigit(c: Char) = c in '0'..'9'

    private fun compareCore(a: String, b: String): Int {
        val m = a.takeWhile(::isDigit)
        val n = b.takeWhile(::isDigit)
        if (m.isNotEmpty() && n.isNotEmpty()) {
            val order = compareDigits(m, n)
            if (order != 0) return order
        } else if (m.isNotEmpty() || n.isNotEmpty()) {
            return if (m.isNotEmpty()) 1 else -1
        }
        return compareNatural(a.drop(m.length), b.drop(n.length))
    }

    /** Numbers come before words (SemVer), and numbers inside words count as numbers ("rc2" before "rc10"). */
    private fun compareIdentifier(a: String, b: String): Int {
        val aIsNumber = a.all(::isDigit)
        val bIsNumber = b.all(::isDigit)
        return when {
            aIsNumber && bIsNumber -> compareDigits(a, b)
            aIsNumber != bIsNumber -> if (aIsNumber) -1 else 1
            else -> compareNatural(a, b)
        }
    }

    private fun compareNatural(a: String, b: String): Int {
        val x = tokens(a)
        val y = tokens(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            if (i >= x.size) return -1
            if (i >= y.size) return 1
            val xIsNumber = isDigit(x[i][0])
            val yIsNumber = isDigit(y[i][0])
            val order = when {
                xIsNumber && yIsNumber -> compareDigits(x[i], y[i])
                xIsNumber != yIsNumber -> if (xIsNumber) -1 else 1
                else -> x[i].compareTo(y[i])
            }
            if (order != 0) return order
        }
        return 0
    }

    private fun tokens(text: String): List<String> {
        val out = ArrayList<String>()
        var start = 0
        for (i in 1..text.length) {
            if (i == text.length || isDigit(text[i]) != isDigit(text[start])) {
                if (i > start) out += text.substring(start, i)
                start = i
            }
        }
        return out
    }

    /** Any length: a date and time as one number doesn't overflow. */
    private fun compareDigits(a: String, b: String): Int {
        val x = a.trimStart('0')
        val y = b.trimStart('0')
        return if (x.length != y.length) x.length.compareTo(y.length) else x.compareTo(y)
    }
}
