package io.github.matguitarist.androidlib.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/**
 * Inline Markdown (bold, italic, strikethrough, code, links, bare web addresses) to styled text. Spans nest, so bold
 * around a link, or a link around bold, both render; escapes (`\_`) show the bare character, except in code, which
 * shows as written; HTML entities (`&amp;`) are decoded; and stray markers left by HTML converters (`****`, an
 * unpaired `**`) are dropped.
 */
object InlineMarkdown {
    /** An escaped character waits as one Unicode sets aside for a program's own use, so no real text has it. */
    private const val ESCAPE_BASE = 0xFDD0
    private const val ESCAPABLE = "\\`*_[]{}()#+-.!|>~"

    private val PREPARED = Regex("""(?<!`)(`+)(?!`).+?(?<!`)\1(?!`)|\\([\\`*_\[\]{}()#+\-.!|>~])|\*{4,}""")
    private val ENTITY = Regex("""&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});""")
    private val ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "hellip" to "…", "mdash" to "—", "ndash" to "–", "copy" to "©", "reg" to "®", "trade" to "™",
        "laquo" to "«", "raquo" to "»", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
    )

    // The groups of TOKEN, in order.
    private const val LINK_TEXT = 1
    private const val LINK_URL = 2
    private const val STRONG_EMPHASIS = 3
    private const val STRONG = 4
    private const val EMPHASIS = 5
    private const val EMPHASIS_LOW = 6
    private const val STRONG_LOW = 7
    private const val CODE = 9 // 8 is its marks
    private const val ANGLE_URL = 10
    private const val STRIKE = 11
    private const val BARE_URL = 12
    private val TOKEN = Regex(
        // A web address may hold pairs of parentheses, as Wikipedia's do.
        """\[((?:[^\[\]]++|\[[^\]]*+])*+)]\(\s*<?((?:[^()\s<>]++|\([^()\s]*+\))++)>?(?:\s[^)]*)?\)""" +
            """|\*\*\*(?=\S)([^*\n]+?)(?<=\S)\*\*\*""" +
            """|\*\*(?=\S)((?:[^*]++|\*(?!\*))+?)\*\*""" +
            """|(?<![*\w])\*(?=\S)([^*\n]+?)\*(?![*\w])""" +
            """|(?<![\p{L}\p{N}_])_(?=\S)([^_\n]+?)_(?![\p{L}\p{N}_])""" +
            """|(?<![\p{L}\p{N}_])__(?=\S)(.+?)(?<=\S)__(?![\p{L}\p{N}_])""" +
            """|(?<!`)(`+)(?!`)(.+?)(?<!`)\8(?!`)""" +
            """|<(https?://[^>\s]+)>""" +
            """|~~(?=\S)(.+?)(?<=\S)~~""" +
            """|(?<![\p{L}\p{N}])(https?://[^\s<>()\[\]]*[^\s<>()\[\].,;:!?'"*_~`])""",
    )

    fun annotate(text: String, linkColor: Color, codeBackground: Color): AnnotatedString {
        val prepared = PREPARED.replace(text) { m ->
            val escaped = m.groupValues[2]
            when {
                escaped.isNotEmpty() -> (ESCAPE_BASE + ESCAPABLE.indexOf(escaped[0])).toChar().toString()
                m.groupValues[1].isNotEmpty() -> m.value
                else -> ""
            }
        }
        return buildAnnotatedString { appendInline(prepared, Colors(linkColor, codeBackground), isInLink = false) }
    }

    private class Colors(val link: Color, val code: Color)

    private fun AnnotatedString.Builder.appendInline(text: String, colors: Colors, isInLink: Boolean) {
        var cursor = 0
        for (m in TOKEN.findAll(text)) {
            appendPlain(text.substring(cursor, m.range.first))
            val g = m.groups
            fun styled(style: SpanStyle, group: Int) {
                pushStyle(style)
                appendInline(g[group]!!.value, colors, isInLink)
                pop()
            }
            when {
                g[LINK_TEXT] != null -> appendLink(restore(g[LINK_URL]!!.value), colors, isInLink) {
                    appendInline(g[LINK_TEXT]!!.value, colors, isInLink = true)
                }
                g[STRONG_EMPHASIS] != null -> styled(SpanStyle(fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic), STRONG_EMPHASIS)
                g[STRONG] != null -> styled(SpanStyle(fontWeight = FontWeight.SemiBold), STRONG)
                g[STRONG_LOW] != null -> styled(SpanStyle(fontWeight = FontWeight.SemiBold), STRONG_LOW)
                g[EMPHASIS] != null -> styled(SpanStyle(fontStyle = FontStyle.Italic), EMPHASIS)
                g[EMPHASIS_LOW] != null -> styled(SpanStyle(fontStyle = FontStyle.Italic), EMPHASIS_LOW)
                g[STRIKE] != null -> styled(SpanStyle(textDecoration = TextDecoration.LineThrough), STRIKE)
                g[CODE] != null -> {
                    pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = colors.code))
                    append(restore(code(g[CODE]!!.value)))
                    pop()
                }
                else -> {
                    val url = restore((g[ANGLE_URL] ?: g[BARE_URL])!!.value)
                    appendLink(url, colors, isInLink) { append(url) }
                }
            }
            cursor = m.range.last + 1
        }
        appendPlain(text.substring(cursor))
    }

    /** A link inside a link is only its text. */
    private fun AnnotatedString.Builder.appendLink(url: String, colors: Colors, isInLink: Boolean, content: () -> Unit) {
        if (isInLink) return content()
        val style = SpanStyle(color = colors.link, textDecoration = TextDecoration.Underline)
        pushLink(LinkAnnotation.Url(url = url, styles = TextLinkStyles(style)))
        content()
        pop()
    }

    private fun AnnotatedString.Builder.appendPlain(text: String) {
        if (text.isNotEmpty()) append(restore(decodeEntities(text.replace("**", ""))))
    }

    /** One space on each side is there to set code off from its marks when it starts or ends with one. */
    private fun code(text: String): String =
        if (text.length > 2 && text.startsWith(" ") && text.endsWith(" ") && text.isNotBlank()) text.substring(1, text.length - 1) else text

    private fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        return ENTITY.replace(text) { m ->
            val name = m.groupValues[1]
            val number = when {
                name.startsWith("#x", ignoreCase = true) -> name.drop(2).toIntOrNull(16)
                name.startsWith("#") -> name.drop(1).toIntOrNull()
                else -> return@replace ENTITIES[name] ?: m.value
            }
            if (number != null && number > 0 && Character.isValidCodePoint(number)) String(Character.toChars(number)) else m.value
        }
    }

    private fun restore(text: String): String = buildString(text.length) {
        for (c in text) append(ESCAPABLE.getOrNull(c.code - ESCAPE_BASE) ?: c)
    }
}
