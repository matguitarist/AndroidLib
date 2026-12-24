package io.github.matguitarist.androidlib.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Zero-dependency Material 3 Compose renderer for [MarkdownBlock] documents.
 * Pass [imageContent] to render [MarkdownBlock.Image] blocks (for example with `AndroidLib:image`'s `RemoteImage`).
 */
@Composable
fun MarkdownBody(
    markdown: String,
    modifier: Modifier = Modifier,
    leadImageUrl: String? = null,
    imageContent: (@Composable (url: String, alt: String) -> Unit)? = null,
) {
    val blocks = remember(markdown, leadImageUrl) {
        MarkdownParser.parse(markdown).filterNot {
            it is MarkdownBlock.Image && MarkdownParser.sameImage(it.url, leadImageUrl)
        }
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        else -> MaterialTheme.typography.titleMedium
                    }
                    val styled = remember(block.text, primaryColor, codeBg) {
                        InlineMarkdown.annotate(block.text, primaryColor, codeBg)
                    }
                    Text(
                        text = styled,
                        style = style,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp).semantics { heading() },
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    val styled = remember(block.text, primaryColor, codeBg) {
                        InlineMarkdown.annotate(block.text, primaryColor, codeBg)
                    }
                    Text(
                        text = styled,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                is MarkdownBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEach { item ->
                            val styled = remember(item, primaryColor, codeBg) {
                                InlineMarkdown.annotate(item, primaryColor, codeBg)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = styled,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.RichList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (20 * item.depth.coerceAtMost(5)).dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = marker(item),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.widthIn(min = if (item.number != null) 20.dp else 0.dp),
                                )
                                Text(
                                    text = inline(item.text),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.Table -> MarkdownTable(block)

                is MarkdownBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            block.lines.forEach { line ->
                                val styled = remember(line, primaryColor, codeBg) {
                                    InlineMarkdown.annotate(line, primaryColor, codeBg)
                                }
                                Text(
                                    text = styled,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontStyle = FontStyle.Italic,
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = block.code,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                }

                is MarkdownBlock.Image -> {
                    imageContent?.invoke(block.url, block.alt)
                }

                MarkdownBlock.Divider -> {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

private fun marker(item: MarkdownBlock.ListItem): String {
    val number = item.number
    return when {
        item.checked == true -> "☑"
        item.checked == false -> "☐"
        number != null -> "$number."
        item.depth % 2 == 0 -> "•"
        else -> "◦"
    }
}

@Composable
private fun inline(text: String): AnnotatedString {
    val link = MaterialTheme.colorScheme.primary
    val code = MaterialTheme.colorScheme.surfaceContainerHigh
    return remember(text, link, code) { InlineMarkdown.annotate(text, link, code) }
}

/** Up to three columns share the width; more scroll sideways, each wide enough to read. */
@Composable
private fun MarkdownTable(table: MarkdownBlock.Table) {
    val scrolls = table.header.size > 3
    Column(if (scrolls) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth()) {
        (listOf(table.header) + table.rows).forEachIndexed { index, cells ->
            if (index > 0) {
                val rule = if (scrolls) Modifier.width((COLUMN_WIDTH * cells.size).dp) else Modifier
                HorizontalDivider(rule, color = MaterialTheme.colorScheme.outlineVariant)
            }
            Row(if (scrolls) Modifier else Modifier.fillMaxWidth()) {
                cells.forEachIndexed { column, cell ->
                    Text(
                        text = inline(cell),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (index == 0) FontWeight.SemiBold else null,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = when (table.alignments[column]) {
                            MarkdownBlock.ColumnAlignment.Start -> TextAlign.Start
                            MarkdownBlock.ColumnAlignment.Center -> TextAlign.Center
                            MarkdownBlock.ColumnAlignment.End -> TextAlign.End
                        },
                        modifier = (if (scrolls) Modifier.width(COLUMN_WIDTH.dp) else Modifier.weight(1f))
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

private const val COLUMN_WIDTH = 140
