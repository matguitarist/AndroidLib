package io.github.matguitarist.androidlib.markdown

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletList(val items: List<String>) : MarkdownBlock
    data class Quote(val lines: List<String>) : MarkdownBlock
    data class CodeBlock(val language: String?, val code: String) : MarkdownBlock
    data object Divider : MarkdownBlock
    data class Image(val url: String, val alt: String) : MarkdownBlock
}

object MarkdownParser {
    /** `![alt](url)`, optionally wrapped in a link: `[![alt](url)](href)`. */
    private val IMAGE = Regex("""\[?!\[([^\]]*)]\(\s*([^)\s]+)[^)]*\)(?:]\([^)]*\))?""")

    private val SPACES = Regex("""\s{2,}""")

    private val LAYOUT_TAG = Regex(
        """</?(?:details|summary|div|span|p|br|sub|sup|kbd|center|picture|source|font)\b[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(markdown: String): List<MarkdownBlock> {
        if (markdown.isBlank()) return emptyList()

        val lines = stripLayoutHtml(markdown.replace("\r\n", "\n").lines())
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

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
                trimmed.startsWith("```") -> {
                    val lang = trimmed.removePrefix("```").trim().ifEmpty { null }
                    i++
                    val codeLines = mutableListOf<String>()
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        codeLines.add(lines[i])
                        i++
                    }
                    if (i < lines.size) i++
                    blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                }
                trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                    blocks.add(MarkdownBlock.Divider)
                    i++
                }
                trimmed.startsWith("#") -> {
                    val hashes = trimmed.takeWhile { it == '#' }.length
                    val rest = trimmed.drop(hashes)
                    if (hashes in 1..6 && (rest.isEmpty() || rest.startsWith(" "))) {
                        blocks.add(MarkdownBlock.Heading(hashes, rest.trim()))
                        i++
                    } else {
                        i = consumeParagraph(lines, i, blocks)
                    }
                }
                trimmed.startsWith(">") -> {
                    val quoteLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                        i++
                    }
                    blocks.add(MarkdownBlock.Quote(quoteLines))
                }
                isBulletLine(trimmed) -> {
                    val items = mutableListOf<String>()
                    while (i < lines.size && isBulletLine(lines[i].trim())) {
                        items.add(stripBullet(lines[i].trim()))
                        i++
                    }
                    blocks.add(MarkdownBlock.BulletList(items))
                }
                else -> {
                    i = consumeParagraph(lines, i, blocks)
                }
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
            if (t.isEmpty() ||
                isImageOnly(t) ||
                t.startsWith("```") ||
                t.startsWith(">") ||
                isBulletLine(t) ||
                t == "---" ||
                t == "***" ||
                t == "___" ||
                (t.startsWith("#") && t.dropWhile { it == '#' }.startsWith(" "))
            ) {
                break
            }
            val text = t.replace(IMAGE, "").replace(SPACES, " ").trim()
            if (text.isNotEmpty()) buf.add(text)
            i++
        }
        if (buf.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(buf.joinToString(" ")))
        }
        return if (i == start) start + 1 else i
    }

    private fun stripLayoutHtml(lines: List<String>): List<String> {
        var inFence = false
        return lines.map { line ->
            if (line.trim().startsWith("```")) inFence = !inFence
            if (inFence) line else LAYOUT_TAG.replace(line, "")
        }
    }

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

    private fun isBulletLine(trimmed: String): Boolean {
        if (trimmed.startsWith("- ") ||
            trimmed.startsWith("* ") ||
            trimmed.startsWith("+ ") ||
            trimmed.startsWith("• ")
        ) {
            return true
        }
        val dotIdx = trimmed.indexOf(". ")
        return dotIdx in 1..3 && trimmed.substring(0, dotIdx).all { it.isDigit() }
    }

    private fun stripBullet(trimmed: String): String {
        if (trimmed.startsWith("- ") ||
            trimmed.startsWith("* ") ||
            trimmed.startsWith("+ ") ||
            trimmed.startsWith("• ")
        ) {
            return trimmed.drop(2).trim()
        }
        val dotIdx = trimmed.indexOf(". ")
        return if (dotIdx > 0) trimmed.substring(dotIdx + 2).trim() else trimmed
    }
}
