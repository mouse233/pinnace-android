package app.pinnace.android.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Renders a Markdown document natively with Compose Material 3 components inside a selectable
 * [LazyColumn].
 */
@Composable
internal fun MarkdownDocument(
    markdown: String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    val colors = MarkdownStyleColors(
        codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest,
        codeForeground = MaterialTheme.colorScheme.onSurface,
        linkColor = MaterialTheme.colorScheme.primary,
    )

    SelectionContainer(modifier = modifier) {
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(blocks) { index, block ->
                MarkdownBlockView(
                    block = block,
                    isFirst = index == 0,
                    colors = colors,
                )
            }
        }
    }
}

internal data class MarkdownStyleColors(
    val codeBackground: Color,
    val codeForeground: Color,
    val linkColor: Color,
)

@Composable
private fun MarkdownBlockView(
    block: MarkdownBlock,
    isFirst: Boolean,
    colors: MarkdownStyleColors,
) {
    when (block) {
        is MarkdownBlock.Heading -> {
            val topSpace = when {
                isFirst -> 0.dp
                block.level <= 2 -> 10.dp
                else -> 4.dp
            }
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
                2 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                3 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                else -> MaterialTheme.typography.titleSmall
            }
            val textColor = if (block.level <= 2) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.primary
            }
            Column(modifier = Modifier.padding(top = topSpace)) {
                Text(
                    text = buildInlineMarkdown(block.text, colors),
                    style = style,
                    color = textColor,
                )
                if (block.level == 1) {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        is MarkdownBlock.Paragraph -> {
            Text(
                text = buildInlineMarkdown(block.text, colors),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        is MarkdownBlock.BulletList -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        Text(
                            text = buildInlineMarkdown(item, colors),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MarkdownBlock.OrderedList -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${item.number}.",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        Text(
                            text = buildInlineMarkdown(item.text, colors),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MarkdownBlock.Blockquote -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(12.dp)) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(2.dp),
                            ),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = buildInlineMarkdown(block.text, colors),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        is MarkdownBlock.CodeBlock -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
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
                        .padding(14.dp),
                )
            }
        }

        is MarkdownBlock.Table -> {
            MarkdownTableView(block = block, colors = colors)
        }

        MarkdownBlock.HorizontalRule -> {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@Composable
private fun MarkdownTableView(
    block: MarkdownBlock.Table,
    colors: MarkdownStyleColors,
) {
    val columnWidths: List<Dp> = remember(block) {
        block.headers.indices.map { col ->
            val maxChars = maxOf(
                block.headers.getOrElse(col) { "" }.length,
                block.rows.maxOfOrNull { row -> row.getOrElse(col) { "" }.length } ?: 0,
            )
            // Approximate readable width per column without cramping long module coordinates.
            (maxChars * 7.5f + 24f).dp.coerceIn(84.dp, 240.dp)
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                block.headers.forEachIndexed { col, header ->
                    Text(
                        text = buildInlineMarkdown(header, colors),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = block.alignments.getOrElse(col) { TableAlignment.Left }.toTextAlign(),
                        modifier = Modifier
                            .width(columnWidths[col])
                            .padding(end = if (col == block.headers.lastIndex) 0.dp else 12.dp),
                    )
                }
            }
            block.rows.forEachIndexed { rowIndex, row ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    row.forEachIndexed { col, cell ->
                        Text(
                            text = buildInlineMarkdown(cell, colors),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = block.alignments.getOrElse(col) { TableAlignment.Left }.toTextAlign(),
                            modifier = Modifier
                                .width(columnWidths[col])
                                .padding(end = if (col == row.lastIndex) 0.dp else 12.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun TableAlignment.toTextAlign(): TextAlign = when (this) {
    TableAlignment.Left -> TextAlign.Start
    TableAlignment.Center -> TextAlign.Center
    TableAlignment.Right -> TextAlign.End
}

/**
 * Parses inline Markdown (`code`, `[label](url)`, bare URLs, `**bold**`, `*italic*`, `~~strike~~`)
 * into an [AnnotatedString] with clickable [LinkAnnotation.Url] spans.
 */
internal fun buildInlineMarkdown(
    text: String,
    colors: MarkdownStyleColors,
): AnnotatedString = buildAnnotatedString {
    appendInlineTokens(text, colors)
}

private fun AnnotatedString.Builder.appendInlineTokens(
    text: String,
    colors: MarkdownStyleColors,
) {
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = colors.linkColor,
            textDecoration = TextDecoration.Underline,
        ),
    )
    var index = 0
    while (index < text.length) {
        // Escaped punctuation (\*, \`, \[, etc.)
        if (text[index] == '\\' && index + 1 < text.length && text[index + 1] in ESCAPABLE_CHARS) {
            append(text[index + 1])
            index += 2
            continue
        }

        // Inline code: `...`
        if (text[index] == '`') {
            val close = text.indexOf('`', startIndex = index + 1)
            if (close != -1) {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = colors.codeBackground,
                        color = colors.codeForeground,
                        fontSize = 12.5.sp,
                    ),
                ) {
                    append(text.substring(index + 1, close))
                }
                index = close + 1
                continue
            }
        }

        // Markdown link: [label](url)
        if (text[index] == '[') {
            val labelEnd = text.indexOf(']', startIndex = index + 1)
            if (labelEnd != -1 && labelEnd + 1 < text.length && text[labelEnd + 1] == '(') {
                val urlEnd = text.indexOf(')', startIndex = labelEnd + 2)
                if (urlEnd != -1) {
                    val label = text.substring(index + 1, labelEnd)
                    val url = text.substring(labelEnd + 2, urlEnd).trim()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        withLink(LinkAnnotation.Url(url, linkStyles)) {
                            appendInlineTokens(label, colors)
                        }
                        index = urlEnd + 1
                        continue
                    }
                }
            }
        }

        // Bare autolink: https://... or http://...
        if (text.startsWith("https://", index) || text.startsWith("http://", index)) {
            var end = index
            while (end < text.length && !text[end].isWhitespace() && text[end] !in "<>[]()\"") {
                end++
            }
            while (end > index && text[end - 1] in ".,;:!?'") {
                end--
            }
            val url = text.substring(index, end)
            withLink(LinkAnnotation.Url(url, linkStyles)) {
                append(url)
            }
            index = end
            continue
        }

        // Bold + Italic: ***...***
        if (text.startsWith("***", index)) {
            val close = text.indexOf("***", startIndex = index + 3)
            if (close != -1) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                    appendInlineTokens(text.substring(index + 3, close), colors)
                }
                index = close + 3
                continue
            }
        }

        // Bold: **...** or __...__
        if (text.startsWith("**", index) || (text.startsWith("__", index) && isDelimiterBoundary(text, index, 2))) {
            val marker = text.substring(index, index + 2)
            val close = findClosingMarker(text, marker, index + 2)
            if (close != -1) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendInlineTokens(text.substring(index + 2, close), colors)
                }
                index = close + 2
                continue
            }
        }

        // Strikethrough: ~~...~~
        if (text.startsWith("~~", index)) {
            val close = text.indexOf("~~", startIndex = index + 2)
            if (close != -1) {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendInlineTokens(text.substring(index + 2, close), colors)
                }
                index = close + 2
                continue
            }
        }

        // Italic: *...* or _..._ (underscore requires non-alphanumeric outer boundary so snake_case stays intact)
        val ch = text[index]
        if ((ch == '*' || (ch == '_' && isDelimiterBoundary(text, index, 1))) &&
            (index + 1 < text.length && !text[index + 1].isWhitespace())
        ) {
            val marker = ch.toString()
            val close = findClosingMarker(text, marker, index + 1)
            if (close != -1 && close > index + 1 && !text[close - 1].isWhitespace()) {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlineTokens(text.substring(index + 1, close), colors)
                }
                index = close + 1
                continue
            }
        }

        append(text[index])
        index++
    }
}

private fun isDelimiterBoundary(text: String, start: Int, markerLen: Int): Boolean {
    val before = if (start > 0) text[start - 1] else ' '
    val after = if (start + markerLen < text.length) text[start + markerLen] else ' '
    return !before.isLetterOrDigit() || !after.isLetterOrDigit()
}

private fun findClosingMarker(text: String, marker: String, fromIndex: Int): Int {
    var pos = fromIndex
    while (pos < text.length) {
        val found = text.indexOf(marker, startIndex = pos)
        if (found == -1) return -1
        if (marker[0] != '_' || isDelimiterBoundary(text, found, marker.length)) {
            return found
        }
        pos = found + marker.length
    }
    return -1
}

private const val ESCAPABLE_CHARS = """\*_`[]()~#+-."""
