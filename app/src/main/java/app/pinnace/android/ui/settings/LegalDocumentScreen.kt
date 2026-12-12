package app.pinnace.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.ui.navigation.LegalDocumentKind
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen destination for legal documents opened from Settings: renders the bundled Markdown
 * third-party notices via [MarkdownDocument] or formats the plain-text Apache License 2.0.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LegalDocumentScreen(
    kind: LegalDocumentKind,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val assetName = when (kind) {
        LegalDocumentKind.License -> "LICENSE.txt"
        LegalDocumentKind.ThirdParty -> "THIRD_PARTY_NOTICES.md"
    }
    val titleRes = when (kind) {
        LegalDocumentKind.License -> R.string.about_license
        LegalDocumentKind.ThirdParty -> R.string.about_third_party_licenses
    }
    val subtitleRes = when (kind) {
        LegalDocumentKind.License -> R.string.about_license_name
        LegalDocumentKind.ThirdParty -> R.string.about_third_party_subtitle
    }

    val content by produceState<Result<String>?>(initialValue = null, assetName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(assetName).bufferedReader().use { it.readText() }
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pinnacePageBackground(),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(titleRes)) },
                subtitle = { Text(stringResource(subtitleRes)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                colors = pinnaceTopAppBarColors(),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        val layoutDirection = LocalLayoutDirection.current
        val bodyPadding = PaddingValues(
            start = insets.calculateStartPadding(layoutDirection) + 16.dp,
            top = insets.calculateTopPadding() + 8.dp,
            end = insets.calculateEndPadding(layoutDirection) + 16.dp,
            bottom = insets.calculateBottomPadding() + 24.dp,
        )

        val result = content
        when {
            result == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(insets),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator(
                        modifier = Modifier.size(36.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            result.isFailure -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bodyPadding),
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.about_legal_load_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            kind == LegalDocumentKind.ThirdParty -> {
                MarkdownDocument(
                    markdown = result.getOrThrow(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = bodyPadding,
                )
            }

            else -> {
                PlainLicenseDocument(
                    text = result.getOrThrow(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = bodyPadding,
                )
            }
        }
    }
}

private sealed interface LicenseBlock {
    data class Banner(val lines: List<String>) : LicenseBlock
    data class Heading(val text: String) : LicenseBlock
    data class Body(val text: String, val indented: Boolean) : LicenseBlock
    data class Boilerplate(val text: String) : LicenseBlock
}

@Composable
private fun PlainLicenseDocument(
    text: String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
) {
    val blocks = remember(text) { parseLicenseBlocks(text) }
    val colors = MarkdownStyleColors(
        codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest,
        codeForeground = MaterialTheme.colorScheme.onSurface,
        linkColor = MaterialTheme.colorScheme.primary,
    )

    SelectionContainer(modifier = modifier) {
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(blocks) { block ->
                when (block) {
                    is LicenseBlock.Banner -> {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                block.lines.forEachIndexed { idx, line ->
                                    Text(
                                        text = buildInlineMarkdown(line, colors),
                                        style = if (idx == 0) {
                                            MaterialTheme.typography.titleLarge.copy(
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        } else {
                                            MaterialTheme.typography.bodyMedium
                                        },
                                        color = if (idx == 0) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }

                    is LicenseBlock.Heading -> {
                        Text(
                            text = block.text,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    is LicenseBlock.Body -> {
                        Text(
                            text = buildInlineMarkdown(block.text, colors),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = if (block.indented) 16.dp else 0.dp),
                        )
                    }

                    is LicenseBlock.Boilerplate -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = buildInlineMarkdown(block.text, colors),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parseLicenseBlocks(raw: String): List<LicenseBlock> {
    val paragraphs = raw.replace("\r\n", "\n")
        .trim()
        .split(Regex("""\n\s*\n"""))
        .map { it.lines().filter { line -> line.isNotBlank() } }
        .filter { it.isNotEmpty() }

    val blocks = mutableListOf<LicenseBlock>()
    paragraphs.forEachIndexed { index, lines ->
        val firstTrimmed = lines.first().trim()
        val joined = lines.joinToString(" ") { it.trim() }
        when {
            index == 0 && firstTrimmed.equals("Apache License", ignoreCase = true) -> {
                blocks += LicenseBlock.Banner(lines.map { it.trim() })
            }

            firstTrimmed.startsWith("TERMS AND CONDITIONS") ||
                firstTrimmed.startsWith("END OF TERMS AND CONDITIONS") ||
                firstTrimmed.startsWith("APPENDIX:") -> {
                blocks += LicenseBlock.Heading(joined)
            }

            firstTrimmed.startsWith("Copyright [") -> {
                val body = lines.joinToString("\n") { it.trim() }
                blocks += LicenseBlock.Boilerplate(body)
            }

            else -> {
                val indented = firstTrimmed.startsWith("(")
                blocks += LicenseBlock.Body(joined, indented)
            }
        }
    }
    return blocks
}
