package io.github.matguitarist.androidlib.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.matguitarist.androidlib.markdown.MarkdownBlock.ColumnAlignment
import io.github.matguitarist.androidlib.markdown.MarkdownBlock.ListItem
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

    @Test
    fun numberedNestedAndTaskListsKeepWhatTheySay() {
        assertEquals(
            listOf(MarkdownBlock.RichList(listOf(ListItem("One", number = 1), ListItem("Two", number = 2), ListItem("Three", number = 3)))),
            MarkdownParser.parse("1. One\n1. Two\n\n1. Three"),
        )
        assertEquals(
            listOf(
                MarkdownBlock.RichList(
                    listOf(ListItem("a"), ListItem("b", depth = 1), ListItem("c", depth = 2), ListItem("d", depth = 1), ListItem("e")),
                ),
            ),
            MarkdownParser.parse("- a\n  - b\n    - c\n  - d\n- e"),
        )
        assertEquals(
            listOf(MarkdownBlock.RichList(listOf(ListItem("done", checked = true), ListItem("to do", checked = false)))),
            MarkdownParser.parse("- [x] done\n- [ ] to do"),
        )
    }

    @Test
    fun listItemsContinueOnIndentedLinesAndBlankLinesDoNotSplitThem() {
        assertEquals(
            listOf(MarkdownBlock.BulletList(listOf("one goes on", "two")), MarkdownBlock.Paragraph("After.")),
            MarkdownParser.parse("- one\n  goes on\n\n- two\n\nAfter."),
        )
        assertEquals(2, MarkdownParser.parse("- bullet\n\n1. number").size)
    }

    @Test
    fun codeInsideAListAndTildeFences() {
        val blocks = MarkdownParser.parse("1. Run\n   ```sh\n   make\n     deep\n   ```\n2. Done\n\n~~~\n```\n~~~")
        assertEquals(MarkdownBlock.CodeBlock("sh", "make\n  deep"), blocks[1])
        assertEquals(MarkdownBlock.RichList(listOf(ListItem("Done", number = 2))), blocks[2])
        assertEquals(MarkdownBlock.CodeBlock(null, "```"), blocks[3])
    }

    @Test
    fun tables() {
        val blocks = MarkdownParser.parse("Sizes:\n| Name | Size |\n|:---|---:|\n| a \\| b | 1 |\n| c |\n\nEnd")
        assertEquals(MarkdownBlock.Paragraph("Sizes:"), blocks[0])
        assertEquals(
            MarkdownBlock.Table(
                listOf("Name", "Size"),
                listOf(listOf("a | b", "1"), listOf("c", "")),
                listOf(ColumnAlignment.Start, ColumnAlignment.End),
            ),
            blocks[1],
        )
        assertEquals(MarkdownBlock.Paragraph("End"), blocks[2])
        assertEquals(MarkdownBlock.Paragraph("a | b"), MarkdownParser.parse("a | b").single())
    }

    @Test
    fun htmlInReleaseNotes() {
        val md = "<!-- Release notes generated\nby a tool -->\n<h2>What's new</h2>\n" +
            "Line one<br>line two with <b>bold</b> and `<br>`\n\n" +
            "<p align=\"center\"><a href=\"https://x.dev\"><img src=\"https://x.dev/a.png\" alt=\"Shot\"></a></p>\n\n" +
            "See <a href=\"https://x.dev/docs\">the docs</a>."
        assertEquals(
            listOf(
                MarkdownBlock.Heading(2, "What's new"),
                MarkdownBlock.Paragraph("Line one line two with **bold** and `<br>`"),
                MarkdownBlock.Image("https://x.dev/a.png", "Shot"),
                MarkdownBlock.Paragraph("See [the docs](https://x.dev/docs)."),
            ),
            MarkdownParser.parse(md),
        )
    }

    private fun render(text: String) = InlineMarkdown.annotate(text, linkColor = Color.Blue, codeBackground = Color.Gray)

    private fun links(text: String) = render(text).let { styled ->
        styled.getLinkAnnotations(0, styled.length).map { styled.text.substring(it.start, it.end) to (it.item as LinkAnnotation.Url).url }
    }

    @Test
    fun linksWithParenthesesAndBareAddresses() {
        val wiki = "https://en.wikipedia.org/wiki/Metroid_(video_game)"
        assertEquals(listOf("Metroid" to wiki), links("[Metroid]($wiki)"))
        assertEquals("Metroid.", render("[Metroid]($wiki).").text)
        val compare = "https://github.com/a/b/compare/v1...v2"
        assertEquals(listOf(compare to compare), links("**Full Changelog**: $compare."))
        assertEquals(listOf("https://a.dev" to "https://a.dev/x"), links("[https://a.dev](https://a.dev/x)"))
        assertEquals(listOf("t" to "https://a.dev"), links("[t](https://a.dev \"Title\")"))
    }

    @Test
    fun codeShowsAsWritten() {
        assertEquals("""C:\_a and **b** & &amp;""", render("""`C:\_a` and `**b**` &amp; `&amp;`""").text)
        assertEquals("a `b` c", render("a `` `b` `` c").text)
    }

    @Test
    fun strikethroughBoldItalicAndBracketsInBold() {
        val struck = render("~~old~~ new")
        assertEquals("old new", struck.text)
        assertEquals(TextDecoration.LineThrough, struck.spanStyles.single().item.textDecoration)
        val both = render("***both***")
        assertEquals("both", both.text)
        assertEquals(FontWeight.SemiBold to FontStyle.Italic, both.spanStyles.single().item.let { it.fontWeight to it.fontStyle })
        assertEquals(FontWeight.SemiBold, render("**[1.0] Title**").spanStyles.single().item.fontWeight)
        assertEquals(FontWeight.SemiBold, render("__bold__").spanStyles.single().item.fontWeight)
        assertEquals("a__b__c", render("a__b__c").text)
        assertEquals("© – A", render("&copy; &#8211; &#x41;").text)
    }

    @Test
    fun hostileTextStaysFast() {
        val started = System.nanoTime()
        for (piece in listOf("[", "**a", "`a", "[a](b", "|-", "*a", "~~a", "<a href='x'>", "(")) {
            val text = piece.repeat(3_000)
            MarkdownParser.parse(text)
            render(text)
        }
        assertTrue("took ${(System.nanoTime() - started) / 1_000_000} ms", System.nanoTime() - started < 5_000_000_000L)
    }
}
