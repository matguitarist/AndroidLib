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
 * Inline Markdown (bold, italic, code, links) to styled text. Spans nest, so bold around a
 * link, or a link around bold, both render; escapes (`\_`) show the bare character; and
 * stray markers left by HTML converters (`****`, an unpaired `**`) are dropped.
 */
object InlineMarkdown {
    private const val ESCAPE_BASE = 0xE000

    private val ESCAPED = Regex("""\\([\\`*_\[\]{}()#+\-.!|>~])""")
    private val STAR_RUNS = Regex("""\*{4,}""")
    private val TOKEN = Regex(
        """\[((?:[^\[\]]|\[[^\]]*])*)]\(([^)\s]+)[^)]*\)""" +
            """|\*\*(?=\S)((?:[^*\[]|\[[^\]]*]\([^)]*\)|\*(?!\*))+?)\*\*""" +
            """|(?<![*\w])\*(?=\S)([^*\n]+?)\*(?![*\w])""" +
            """|(?<![\p{L}\p{N}_])_(?=\S)([^_\n]+?)_(?![\p{L}\p{N}_])""" +
            """|`([^`]+)`""" +
            """|<(https?://[^>\s]+)>""",
    )

    fun annotate(text: String, linkColor: Color, codeBackground: Color): AnnotatedString {
        val prepared = ESCAPED.replace(STAR_RUNS.replace(text, "")) {
            (ESCAPE_BASE + it.groupValues[1][0].code).toChar().toString()
        }
        return buildAnnotatedString { appendInline(prepared, linkColor, codeBackground) }
    }

    private fun AnnotatedString.Builder.appendInline(text: String, link: Color, code: Color) {
        var cursor = 0
        for (m in TOKEN.findAll(text)) {
            appendPlain(text.substring(cursor, m.range.first))
            val g = m.groups
            when {
                g[1] != null -> {
                    pushLink(
                        LinkAnnotation.Url(
                            url = restore(g[2]!!.value),
                            styles = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)),
                        ),
                    )
                    appendInline(g[1]!!.value, link, code)
                    pop()
                }
                g[3] != null -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    appendInline(g[3]!!.value, link, code)
                    pop()
                }
                g[4] != null || g[5] != null -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    appendInline((g[4] ?: g[5])!!.value, link, code)
                    pop()
                }
                g[7] != null -> {
                    val url = restore(g[7]!!.value)
                    pushLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)),
                        ),
                    )
                    append(url)
                    pop()
                }
                g[6] != null -> {
                    pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code))
                    append(restore(g[6]!!.value))
                    pop()
                }
            }
            cursor = m.range.last + 1
        }
        appendPlain(text.substring(cursor))
    }

    private fun AnnotatedString.Builder.appendPlain(text: String) {
        if (text.isNotEmpty()) append(restore(text.replace("**", "")))
    }

    private fun restore(text: String): String = buildString(text.length) {
        for (c in text) {
            val code = c.code - ESCAPE_BASE
            append(if (code in 0..0x7F) code.toChar() else c)
        }
    }
}
