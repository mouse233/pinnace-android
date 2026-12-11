package app.pinnace.android.ui.settings

/** Block-level elements produced by [parseMarkdown]. */
internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletList(val items: List<String>) : MarkdownBlock
    data class OrderedList(val items: List<OrderedItem>) : MarkdownBlock
    data class Blockquote(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String?, val code: String) : MarkdownBlock
    data class Table(
        val headers: List<String>,
        val rows: List<List<String>>,
        val alignments: List<TableAlignment>,
    ) : MarkdownBlock

    data object HorizontalRule : MarkdownBlock
}

internal data class OrderedItem(val number: Int, val text: String)

internal enum class TableAlignment { Left, Center, Right }

/**
 * Lightweight, zero-dependency Markdown parser targeting CommonMark + GFM tables, lists, fenced
 * code blocks, blockquotes, and headings for local legal and documentation assets.
 */
internal fun parseMarkdown(source: String): List<MarkdownBlock> {
    val lines = source.replace("\r\n", "\n").replace("\r", "\n").lines()
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0

    while (i < lines.size) {
        val raw = lines[i]
        val trimmed = raw.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // Fenced code block (``` or ~~~)
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            val fence = trimmed.take(3)
            val language = trimmed.drop(3).trim().ifEmpty { null }
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                codeLines += lines[i]
                i++
            }
            if (i < lines.size) i++
            blocks += MarkdownBlock.CodeBlock(language, codeLines.joinToString("\n"))
            continue
        }

        // ATX Heading (# .. ######)
        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            val text = headingMatch.groupValues[2].trim().removeSuffix("#").trim()
            blocks += MarkdownBlock.Heading(level, text)
            i++
            continue
        }

        // Horizontal rule (---, ***, ___)
        if (HR_REGEX.matches(trimmed)) {
            blocks += MarkdownBlock.HorizontalRule
            i++
            continue
        }

        // GFM pipe table: header row followed by | --- | --- | separator row
        if (i + 1 < lines.size && looksLikeTableRow(trimmed) && isTableSeparator(lines[i + 1].trim())) {
            val headers = splitTableRow(trimmed)
            val alignments = parseTableAlignments(lines[i + 1].trim(), headers.size)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size) {
                val rowTrimmed = lines[i].trim()
                if (rowTrimmed.isEmpty() || !looksLikeTableRow(rowTrimmed)) break
                val cells = splitTableRow(rowTrimmed)
                val normalized = List(headers.size) { col -> cells.getOrElse(col) { "" } }
                rows += normalized
                i++
            }
            blocks += MarkdownBlock.Table(headers, rows, alignments)
            continue
        }

        // Blockquote (> ...)
        if (trimmed.startsWith(">")) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines += lines[i].trim().removePrefix(">").trimStart()
                i++
            }
            blocks += MarkdownBlock.Blockquote(quoteLines.joinToString("\n"))
            continue
        }

        // Unordered list (- , * , + ) with indented continuation lines
        if (BULLET_REGEX.matches(raw)) {
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val line = lines[i]
                val bulletMatch = BULLET_REGEX.matchEntire(line)
                if (bulletMatch != null) {
                    items += bulletMatch.groupValues[1].trim()
                    i++
                } else if (items.isNotEmpty() && isListContinuation(line)) {
                    items[items.lastIndex] = items.last() + " " + line.trim()
                    i++
                } else {
                    break
                }
            }
            blocks += MarkdownBlock.BulletList(items)
            continue
        }

        // Ordered list (1. ...) with indented continuation lines
        if (ORDERED_REGEX.matches(raw)) {
            val items = mutableListOf<OrderedItem>()
            while (i < lines.size) {
                val line = lines[i]
                val orderedMatch = ORDERED_REGEX.matchEntire(line)
                if (orderedMatch != null) {
                    val number = orderedMatch.groupValues[1].toIntOrNull() ?: (items.size + 1)
                    items += OrderedItem(number, orderedMatch.groupValues[2].trim())
                    i++
                } else if (items.isNotEmpty() && isListContinuation(line)) {
                    val prev = items.last()
                    items[items.lastIndex] = prev.copy(text = prev.text + " " + line.trim())
                    i++
                } else {
                    break
                }
            }
            blocks += MarkdownBlock.OrderedList(items)
            continue
        }

        // Paragraph: collect contiguous plain text lines until a block boundary
        val paragraphLines = mutableListOf<String>()
        while (i < lines.size) {
            val current = lines[i]
            val currentTrimmed = current.trim()
            if (currentTrimmed.isEmpty() ||
                currentTrimmed.startsWith("```") ||
                currentTrimmed.startsWith("~~~") ||
                HEADING_REGEX.matches(currentTrimmed) ||
                HR_REGEX.matches(currentTrimmed) ||
                currentTrimmed.startsWith(">") ||
                BULLET_REGEX.matches(current) ||
                ORDERED_REGEX.matches(current) ||
                (i + 1 < lines.size && looksLikeTableRow(currentTrimmed) && isTableSeparator(lines[i + 1].trim()))
            ) {
                break
            }
            paragraphLines += currentTrimmed
            i++
        }
        if (paragraphLines.isNotEmpty()) {
            blocks += MarkdownBlock.Paragraph(paragraphLines.joinToString(" "))
        }
    }

    return blocks
}

private fun isListContinuation(line: String): Boolean {
    if (line.isBlank()) return false
    if (BULLET_REGEX.matches(line) || ORDERED_REGEX.matches(line)) return false
    val trimmed = line.trim()
    if (HEADING_REGEX.matches(trimmed) || HR_REGEX.matches(trimmed) || trimmed.startsWith(">")) {
        return false
    }
    return line.startsWith("  ") || line.startsWith("\t")
}

private fun looksLikeTableRow(trimmed: String): Boolean =
    trimmed.contains('|') && trimmed.length >= 3

private fun isTableSeparator(trimmed: String): Boolean {
    if (!trimmed.contains('|')) return false
    val cells = splitTableRow(trimmed)
    return cells.isNotEmpty() && cells.all { cell -> TABLE_SEP_CELL_REGEX.matches(cell.trim()) }
}

private fun splitTableRow(trimmed: String): List<String> {
    var s = trimmed
    if (s.startsWith("|")) s = s.drop(1)
    if (s.endsWith("|")) s = s.dropLast(1)
    return s.split('|').map { it.trim() }
}

private fun parseTableAlignments(separator: String, count: Int): List<TableAlignment> {
    val cells = splitTableRow(separator)
    return List(count) { idx ->
        val cell = cells.getOrElse(idx) { "" }.trim()
        when {
            cell.startsWith(":") && cell.endsWith(":") -> TableAlignment.Center
            cell.endsWith(":") -> TableAlignment.Right
            else -> TableAlignment.Left
        }
    }
}

private val HEADING_REGEX = Regex("""^(#{1,6})\s+(.+)$""")
private val HR_REGEX = Regex("""^(?:-{3,}|\*{3,}|_{3,})$""")
private val BULLET_REGEX = Regex("""^\s*[-*+]\s+(.+)$""")
private val ORDERED_REGEX = Regex("""^\s*(\d+)[.)]\s+(.+)$""")
private val TABLE_SEP_CELL_REGEX = Regex("""^:?-{3,}:?$""")
