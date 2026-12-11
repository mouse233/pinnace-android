package app.pinnace.android.ui.settings

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parses headings paragraphs and rules`() {
        val blocks = parseMarkdown(
            """
            # Third-party notices

            First line
            second line.

            ---

            ## Section Two
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                MarkdownBlock.Heading(1, "Third-party notices"),
                MarkdownBlock.Paragraph("First line second line."),
                MarkdownBlock.HorizontalRule,
                MarkdownBlock.Heading(2, "Section Two"),
            ),
            blocks,
        )
    }

    @Test
    fun `joins wrapped list item continuations`() {
        val blocks = parseMarkdown(
            """
            - `Core/vendor/nix`: MIT
            - `Core/vendor/webrtc-ice`: MIT OR Apache-2.0
              (`LICENSE-MIT`, `LICENSE-APACHE`)
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                MarkdownBlock.BulletList(
                    listOf(
                        "`Core/vendor/nix`: MIT",
                        "`Core/vendor/webrtc-ice`: MIT OR Apache-2.0 (`LICENSE-MIT`, `LICENSE-APACHE`)",
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `parses gfm tables with alignments`() {
        val blocks = parseMarkdown(
            """
            | Module | Version | License |
            | --- | :---: | ---: |
            | `wireguard-go` | `v0.0.1` | MIT |
            | gVisor | 1.0 | Apache-2.0 |
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                MarkdownBlock.Table(
                    headers = listOf("Module", "Version", "License"),
                    rows = listOf(
                        listOf("`wireguard-go`", "`v0.0.1`", "MIT"),
                        listOf("gVisor", "1.0", "Apache-2.0"),
                    ),
                    alignments = listOf(
                        TableAlignment.Left,
                        TableAlignment.Center,
                        TableAlignment.Right,
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `parses fenced code blocks and blockquotes`() {
        val blocks = parseMarkdown(
            """
            > Quoted note
            > second line

            ```kotlin
            val x = 1
            ```
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                MarkdownBlock.Blockquote("Quoted note\nsecond line"),
                MarkdownBlock.CodeBlock("kotlin", "val x = 1"),
            ),
            blocks,
        )
    }

    @Test
    fun `inline parser keeps snake case identifiers intact and attaches url links`() {
        val annotated = buildInlineMarkdown(
            "Crate `askama_derive` and pinnace_ffi at https://example.com/repo and [docs](https://example.com/docs).",
            MarkdownStyleColors(
                codeBackground = Color.LightGray,
                codeForeground = Color.Black,
                linkColor = Color.Blue,
            ),
        )

        assertEquals(
            "Crate askama_derive and pinnace_ffi at https://example.com/repo and docs.",
            annotated.text,
        )
        val links = annotated.getLinkAnnotations(0, annotated.length)
        assertEquals(2, links.size)
        assertTrue(links.any { it.item.toString().contains("https://example.com/repo") })
        assertTrue(links.any { it.item.toString().contains("https://example.com/docs") })
    }
}
