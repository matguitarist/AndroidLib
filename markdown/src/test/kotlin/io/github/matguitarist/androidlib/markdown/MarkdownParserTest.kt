package io.github.matguitarist.androidlib.markdown

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun parsesHeadingsParagraphsBulletsQuotesCodeAndDivider() {
        val md = """
            # Title
            Hello world.

            - One
            - Two

            > A quote

            ```kotlin
            val x = 1
            ```

            ---
        """.trimIndent()
        val blocks = MarkdownParser.parse(md)
        assertEquals(
            listOf(
                MarkdownBlock.Heading(1, "Title"),
                MarkdownBlock.Paragraph("Hello world."),
                MarkdownBlock.BulletList(listOf("One", "Two")),
                MarkdownBlock.Quote(listOf("A quote")),
                MarkdownBlock.CodeBlock("kotlin", "val x = 1"),
                MarkdownBlock.Divider,
            ),
            blocks,
        )
    }

    @Test
    fun normalizesAndDeduplicatesImages() {
        assertEquals("https://example.com/a.png", MarkdownParser.normalizeImageUrl("http://example.com/a.png"))
        assertEquals("https://example.com/a.png", MarkdownParser.normalizeImageUrl("//example.com/a.png"))
        assertNull(MarkdownParser.normalizeImageUrl("file:///etc/passwd"))
        assertTrue(MarkdownParser.sameImage("https://example.com/a.png?w=800", "http://example.com/a.png"))
        assertFalse(MarkdownParser.sameImage("https://example.com/a.png", "https://example.com/b.png"))
    }

    @Test
    fun inlineMarkdownHandlesNestedBoldLinksCodeAndEscapes() {
        val styled = InlineMarkdown.annotate(
            "**[Hello](https://example.com)** `code` \\*raw\\*",
            linkColor = Color.Blue,
            codeBackground = Color.Gray,
        )
        assertEquals("Hello code *raw*", styled.text)
    }
}
