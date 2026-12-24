package io.github.matguitarist.androidlib.markdown

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock

    /** A plain list: bullets only, one level. */
    data class BulletList(val items: List<String>) : MarkdownBlock

    /** A list with numbers, checkboxes, or lists inside it. */
    data class RichList(val items: List<ListItem>) : MarkdownBlock
    data class Quote(val lines: List<String>) : MarkdownBlock
    data class CodeBlock(val language: String?, val code: String) : MarkdownBlock
    data object Divider : MarkdownBlock
    data class Image(val url: String, val alt: String) : MarkdownBlock

    /** Every row has as many cells as [header]. */
    data class Table(
        val header: List<String>,
        val rows: List<List<String>>,
        val alignments: List<ColumnAlignment>,
    ) : MarkdownBlock

    /** [number] is null for a bullet, [checked] for an item without a checkbox. [depth] is 0 for the outer list. */
    data class ListItem(val text: String, val depth: Int = 0, val number: Int? = null, val checked: Boolean? = null)

    enum class ColumnAlignment { Start, Center, End }
}

object MarkdownParser {
    /** `![alt](url)`, optionally wrapped in a link: `[![alt](url)](href)`. */
    private val IMAGE = Regex("""\[?!\[([^\]]*)]\(\s*([^)\s]+)[^)]*\)(?:]\([^)]*\))?""")

    private val SPACES = Regex("""\s{2,}""")
    private val LIST_ITEM = Regex("""^(\s*)([-*+•]|\d{1,3}[.)])\s+(\S.*)$""")
    private val CHECKBOX = Regex("""^\[([ xX])]\s+(.*)$""")
    private val DIVIDER = Regex("""^([-*_])(?:\s*\1){2,}$""")
    private val TABLE_RULE = Regex("""^\|?\s*:?-+:?\s*(?:\|\s*:?-+:?\s*)*\|?$""")
    private val ALERT = Regex("""^\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]$""", RegexOption.IGNORE_CASE)

    fun parse(markdown: String): List<MarkdownBlock> {
        if (markdown.isBlank()) return emptyList()

        val lines = MarkdownHtml.toMarkdown(markdown.replace("\r\n", "\n").lines())
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            val fence = Fence.opening(line)

            when {
                trimmed.isEmpty() -> i++
                isImageOnly(trimmed) -> {
                    IMAGE.findAll(trimmed).forEach { m ->
                        normalizeImageUrl(m.groupValues[2])?.let { url ->
                            blocks.add(MarkdownBlock.Image(url, m.groupValues[1].trim()))
                        }
                    }
                    i++
                }
                fence != null -> {
                    i++
                    val codeLines = mutableListOf<String>()
                    while (i < lines.size && !fence.isClosedBy(lines[i])) {
                        codeLines.add(fence.unindent(lines[i]))
                        i++
                    }
                    if (i < lines.size) i++
                    blocks.add(MarkdownBlock.CodeBlock(fence.language, codeLines.joinToString("\n")))
                }
                DIVIDER.matches(trimmed) -> {
                    blocks.add(MarkdownBlock.Divider)
                    i++
                }
                isHeading(trimmed) -> {
                    val level = trimmed.takeWhile { it == '#' }.length
                    val text = trimmed.drop(level).trim()
                    // "## Title ##": the closing marks aren't part of the title.
                    val closing = text.trimEnd('#')
                    blocks.add(MarkdownBlock.Heading(level, if (closing.isEmpty() || closing.endsWith(" ")) closing.trim() else text))
                    i++
                }
                trimmed.startsWith(">") -> {
                    val quoteLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        val text = lines[i].trim().removePrefix(">").trimStart()
                        val alert = ALERT.matchEntire(text)?.groupValues?.get(1)
                        quoteLines.add(if (alert == null) text else "**" + alert.lowercase().replaceFirstChar(Char::uppercase) + "**")
                        i++
                    }
                    blocks.add(MarkdownBlock.Quote(quoteLines))
                }
                isTableStart(lines, i) -> i = consumeTable(lines, i, blocks)
                LIST_ITEM.matches(line) -> i = consumeList(lines, i, blocks)
                else -> i = consumeParagraph(lines, i, blocks)
            }
        }

        return blocks
    }

    private fun consumeParagraph(
        lines: List<String>,
        start: Int,
        blocks: MutableList<MarkdownBlock>,
    ): Int {
        val buf = mutableListOf<String>()
        var i = start
        while (i < lines.size) {
            val t = lines[i].trim()
            if (t.isEmpty() || (i > start && (startsBlock(lines[i]) || isTableStart(lines, i)))) break
            val text = t.replace(IMAGE, "").replace(SPACES, " ").trim()
            if (text.isNotEmpty()) buf.add(text)
            i++
        }
        if (buf.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(buf.joinToString(" ")))
        }
        return i
    }

    private fun consumeList(lines: List<String>, start: Int, blocks: MutableList<MarkdownBlock>): Int {
        val items = mutableListOf<MarkdownBlock.ListItem>()
        val indents = ArrayList<Int>()
        val numbers = ArrayList<Int?>()
        var i = start
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                // Blank lines between items don't end the list; a list of the other kind after them is a new one.
                val next = (i until lines.size).firstOrNull { lines[it].isNotBlank() } ?: break
                val match = LIST_ITEM.find(lines[next])?.takeUnless { DIVIDER.matches(lines[next].trim()) } ?: break
                val isOuter = width(match.groupValues[1]) <= indents.first() + 1
                if (isOuter && match.groupValues[2][0].isDigit() != (items.first().number != null)) break
                i = next
                continue
            }
            val match = LIST_ITEM.find(line)?.takeUnless { DIVIDER.matches(line.trim()) }
            if (match != null) {
                val indent = width(match.groupValues[1])
                while (indents.size > 1 && indent < indents.last()) {
                    indents.removeAt(indents.lastIndex)
                    numbers.removeAt(numbers.lastIndex)
                }
                if (indents.isEmpty() || indent > indents.last() + 1) {
                    indents.add(indent)
                    numbers.add(null)
                }
                // Numbers count up from the first, whatever the later ones say ("1. 1. 1." reads 1, 2, 3).
                val written = match.groupValues[2].dropLast(1).toIntOrNull()
                val number = written?.let { numbers.last()?.plus(1) ?: it }
                numbers[numbers.lastIndex] = number
                val checkbox = CHECKBOX.matchEntire(match.groupValues[3])
                items += MarkdownBlock.ListItem(
                    text = (checkbox?.groupValues?.get(2) ?: match.groupValues[3]).trim(),
                    depth = indents.lastIndex,
                    number = number,
                    checked = checkbox?.let { it.groupValues[1] != " " },
                )
            } else if (width(line.takeWhile { it.isWhitespace() }) >= 2 && !startsBlock(line)) {
                items[items.lastIndex] = items.last().let { it.copy(text = it.text + " " + line.trim()) }
            } else {
                break
            }
            i++
        }
        val isPlain = items.all { it.depth == 0 && it.number == null && it.checked == null }
        blocks.add(if (isPlain) MarkdownBlock.BulletList(items.map { it.text }) else MarkdownBlock.RichList(items))
        return i
    }

    private fun consumeTable(lines: List<String>, start: Int, blocks: MutableList<MarkdownBlock>): Int {
        val header = cells(lines[start])
        val alignments = cells(lines[start + 1]).map { rule ->
            when {
                rule.startsWith(":") && rule.endsWith(":") -> MarkdownBlock.ColumnAlignment.Center
                rule.endsWith(":") -> MarkdownBlock.ColumnAlignment.End
                else -> MarkdownBlock.ColumnAlignment.Start
            }
        }
        val rows = mutableListOf<List<String>>()
        var i = start + 2
        while (i < lines.size && lines[i].contains('|') && !startsBlock(lines[i])) {
            val row = cells(lines[i])
            rows += List(header.size) { row.getOrElse(it) { "" } }
            i++
        }
        blocks.add(MarkdownBlock.Table(header, rows, alignments))
        return i
    }

    private fun isTableStart(lines: List<String>, i: Int): Boolean {
        val rule = lines.getOrNull(i + 1)?.trim() ?: return false
        return lines[i].contains('|') && rule.contains('|') && TABLE_RULE.matches(rule) && cells(lines[i]).size == cells(rule).size
    }

    /** The cells of "| a | b |". `\|` is a bar inside a cell. */
    private fun cells(line: String): List<String> {
        val text = line.trim().removePrefix("|")
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && text.getOrNull(i + 1) == '|') {
                cell.append('|')
                i++
            } else if (c == '|') {
                cells += cell.toString().trim()
                cell.clear()
            } else {
                cell.append(c)
            }
            i++
        }
        if (cell.isNotBlank()) cells += cell.toString().trim()
        return cells
    }

    private fun startsBlock(line: String): Boolean {
        val t = line.trim()
        return isImageOnly(t) || Fence.opening(line) != null || t.startsWith(">") || DIVIDER.matches(t) || isHeading(t) || LIST_ITEM.matches(line)
    }

    private fun isHeading(trimmed: String): Boolean {
        val hashes = trimmed.takeWhile { it == '#' }.length
        return hashes in 1..6 && (trimmed.length == hashes || trimmed[hashes] == ' ')
    }

    private fun width(indent: String): Int = indent.sumOf { if (it == '\t') 4 else 1 }

    private fun isImageOnly(trimmed: String): Boolean =
        (trimmed.startsWith("![") || trimmed.startsWith("[![")) &&
            IMAGE.replace(trimmed, "").isBlank()

    /** Web images only; `http` is upgraded because Android blocks cleartext. */
    fun normalizeImageUrl(raw: String): String? {
        val url = raw.trim()
        return when {
            url.startsWith("https://") -> url
            url.startsWith("http://") -> "https://" + url.removePrefix("http://")
            url.startsWith("//") -> "https:$url"
            else -> null
        }
    }

    /** Same picture whatever the scheme or query, so a reader can skip a hero image's duplicate. */
    fun sameImage(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        fun key(u: String) = u.substringAfter("://").substringBefore('?')
        return key(a) == key(b)
    }
}

/** An open code fence: ``````` or `~~~`, closed by at least as many of the same mark. */
internal class Fence private constructor(private val mark: Char, private val length: Int, private val indent: Int, val language: String?) {
    fun isClosedBy(line: String): Boolean {
        val t = line.trim()
        return t.length >= length && t.all { it == mark }
    }

    /** A block inside a list is indented with it; its code isn't. */
    fun unindent(line: String): String = line.drop(line.take(indent).takeWhile { it == ' ' }.length)

    companion object {
        private val OPENING = Regex("""^(\s*)(`{3,}|~{3,})([^`]*)$""")

        fun opening(line: String): Fence? {
            val (indent, marks, info) = OPENING.matchEntire(line)?.destructured ?: return null
            return Fence(marks[0], marks.length, indent.length, info.trim().substringBefore(' ').ifEmpty { null })
        }
    }
}
