package io.github.matguitarist.androidlib.markdown

/** The HTML that release notes and READMEs mix in: turned into Markdown when it says something, dropped when it's layout. */
internal object MarkdownHtml {
    private val COMMENT = Regex("""<!--.*?-->""")
    private val CODE = Regex("""(?<!`)(`+)(?!`).+?(?<!`)\1(?!`)""")
    private val BREAK = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val IMG = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SRC = Regex("""\bsrc\s*=\s*["']([^"'\s]+)["']""", RegexOption.IGNORE_CASE)
    private val ALT = Regex("""\balt\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val LINK = Regex("""<a\b[^>]*\bhref\s*=\s*["']([^"'\s]+)["'][^>]*>(.*?)</a>""", RegexOption.IGNORE_CASE)
    private val HEADING = Regex("""^\s*<h([1-6])\b[^>]*>(.*?)(?:</h[1-6]>)?\s*$""", RegexOption.IGNORE_CASE)
    private val STRONG = Regex("""</?(?:b|strong)>""", RegexOption.IGNORE_CASE)
    private val EMPHASIS = Regex("""</?(?:i|em)>""", RegexOption.IGNORE_CASE)
    private val CODE_TAG = Regex("""</?code>""", RegexOption.IGNORE_CASE)
    private val LAYOUT = Regex(
        """</?(?:details|summary|div|span|p|a|sub|sup|kbd|center|picture|source|font|h[1-6]|ul|ol)\b[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    /** Fenced code and `code` stay as written. */
    fun toMarkdown(lines: List<String>): List<String> {
        val out = ArrayList<String>(lines.size)
        var fence: Fence? = null
        var isInComment = false
        for (raw in lines) {
            val open = fence
            if (open != null) {
                out += raw
                if (open.isClosedBy(raw)) fence = null
                continue
            }
            var line = raw
            if (isInComment) {
                val end = line.indexOf("-->")
                if (end < 0) continue
                line = line.substring(end + 3)
                isInComment = false
            }
            fence = Fence.opening(line)
            if (fence == null && line.contains('<')) {
                line = outsideCode(line) { COMMENT.replace(it, "") }
                val start = line.indexOf("<!--")
                if (start >= 0 && line.take(start).count { it == '`' } % 2 == 0) {
                    line = line.take(start)
                    isInComment = true
                }
                line = HEADING.replace(line) { "#".repeat(it.groupValues[1].toInt()) + " " + it.groupValues[2] }
                line = outsideCode(line, ::replaceTags)
            }
            out += line
        }
        return out
    }

    private fun replaceTags(text: String): String {
        var line = BREAK.replace(text, " ")
        line = IMG.replace(line) { tag ->
            val source = SRC.find(tag.value)?.groupValues?.get(1)
            val alt = ALT.find(tag.value)?.groupValues?.get(1).orEmpty().filter { it != '[' && it != ']' }
            if (source == null) "" else "![$alt]($source)"
        }
        line = LINK.replace(line) { "[" + it.groupValues[2].trim() + "](" + it.groupValues[1] + ")" }
        line = STRONG.replace(line, "**")
        line = EMPHASIS.replace(line, "*")
        line = CODE_TAG.replace(line, "`")
        return LAYOUT.replace(line, "")
    }

    private fun outsideCode(line: String, change: (String) -> String): String {
        if (!line.contains('`')) return change(line)
        val out = StringBuilder()
        var cursor = 0
        for (code in CODE.findAll(line)) {
            out.append(change(line.substring(cursor, code.range.first))).append(code.value)
            cursor = code.range.last + 1
        }
        return out.append(change(line.substring(cursor))).toString()
    }
}
