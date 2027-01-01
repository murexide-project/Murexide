package com.juhao.murexide.ui.components

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.utils.BrowserLauncher

import android.os.Build
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.juhao.murexide.ui.theme.UiState
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.model.MarkdownState
import com.mikepenz.markdown.model.ReferenceLinkHandler
import com.mikepenz.markdown.model.rememberMarkdownState
import com.mikepenz.markdown.m3.markdownTypography
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.LatexAutoWrap
import com.hrm.latex.renderer.measure.rememberLatexMeasurer
import com.hrm.latex.renderer.model.LatexConfig
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotatorConfig
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import java.util.Collections
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import androidx.core.net.toUri

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    backgroundColor: Color = Color.Transparent,
    onImageClick: ((String) -> Unit)? = null,
    imageReferer: String? = "https://myapp.jwznb.com",
    highlightKeyword: String = "",
    enableTextSelection: Boolean = true,
    persistRenderState: Boolean = true
) {
    val context = LocalContext.current
    val latexEnabled = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.M }
    val displayMarkdown = if (persistRenderState) {
        markdown
    } else {
        rememberStreamingMarkdown(markdown)
    }
    val normalizedMarkdown = MarkdownRendererCache.getNormalizedMarkdown(displayMarkdown)
    val segments = MarkdownRendererCache.getSegments(normalizedMarkdown)
    val inheritedFootnotes = LocalMarkdownFootnotes.current
    val footnotes = remember(inheritedFootnotes, displayMarkdown) {
        inheritedFootnotes ?: MarkdownFootnoteNotes(MarkdownRendererCache.getFootnoteNotes(displayMarkdown))
    }
    var footnoteDialog by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val handleLink: (String) -> Unit = { url ->
        if (url.startsWith("#fn-")) {
            val number = url.removePrefix("#fn-").substringBefore('?').toIntOrNull()
            if (number != null) {
                val note = footnotes.notes[number]
                if (note != null) {
                    footnoteDialog = number to note
                }
            }
        } else {
            try {
                openMarkdownLink(context, url)
            } catch (_: Exception) {
            }
        }
    }
    val latexConfig = remember(textColor, context) {
        LatexConfig(
            fontSize = 16.sp,
            theme = com.hrm.latex.renderer.model.LatexTheme.auto(
                light = com.hrm.latex.renderer.model.LatexThemeColors(color = textColor),
                dark = com.hrm.latex.renderer.model.LatexThemeColors(color = textColor)
            ),
            accessibilityEnabled = true,
            onHyperlinkClick = { url ->
                try {
                    openMarkdownLink(context, url)
                } catch (_: Exception) {
                }
            }
        )
    }

    CompositionLocalProvider(LocalMarkdownFootnotes provides footnotes) {
    Column(
        modifier = modifier.background(backgroundColor),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        segments.forEach { segment ->
            when (segment) {
                is MarkdownSegment.Text -> {
                    if (segment.content.isNotBlank()) {
                        val taskRuns = MarkdownRendererCache.getTaskRuns(segment.content)
                        val textContent: @Composable () -> Unit = {
                            Column {
                                taskRuns.forEach { run ->
                                    when (run) {
                                        is TaskRun.Markdown -> {
                                            if (run.content.isBlank()) return@forEach
                                            MarkdownRendererCache.getMarkdownRenderBlocks(run.content).forEach { block ->
                                                if (block.isNotBlank()) {
                                                    MarkdownTextRun(
                                                        content = block,
                                                        latexConfig = latexConfig,
                                                        latexEnabled = latexEnabled,
                                                        highlightKeyword = highlightKeyword,
                                                        persistRenderState = persistRenderState,
                                                        enableTextSelection = enableTextSelection,
                                                        onLinkClicked = handleLink
                                                    )
                                                }
                                            }
                                        }
                                        is TaskRun.Task -> {
                                            Row(
                                                modifier = Modifier
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (run.checked) {
                                                        AppIcons.CheckBox
                                                    } else {
                                                        AppIcons.CheckBoxOutlineBlank
                                                    },
                                                    contentDescription = if (run.checked) "checked task" else "unchecked task",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box {
                                                    MarkdownTextRun(
                                                        content = run.content,
                                                        latexConfig = latexConfig,
                                                        latexEnabled = latexEnabled,
                                                        highlightKeyword = highlightKeyword,
                                                        persistRenderState = persistRenderState,
                                                        enableTextSelection = enableTextSelection,
                                                        onLinkClicked = handleLink
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        textContent()
                    }
                }

                is MarkdownSegment.Image -> {
                    MarkdownInlineImage(
                        url = segment.url,
                        alt = segment.alt,
                        imageReferer = imageReferer,
                        onClick = { url ->
                            val link = segment.linkUrl
                            if (link != null) {
                                handleLink(link)
                            } else {
                                onImageClick?.invoke(url) ?: showMediaViewer(
                                    context = context,
                                    items = listOf(imageMediaItem(url))
                                )
                            }
                        }
                    )
                }

                is MarkdownSegment.Blockquote -> {
                    MarkdownBlockquote {
                        MarkdownText(
                            markdown = segment.content,
                            textColor = textColor,
                            backgroundColor = Color.Transparent,
                            onImageClick = onImageClick,
                            imageReferer = imageReferer,
                            highlightKeyword = highlightKeyword,
                            enableTextSelection = enableTextSelection,
                            persistRenderState = persistRenderState
                        )
                    }
                }

                is MarkdownSegment.CodeBlock -> {
                    CodeBlockComponent(
                        code = segment.code,
                        language = segment.language,
                        enableTextSelection = enableTextSelection
                    )
                }

                is MarkdownSegment.Details -> {
                    MarkdownDetailsBlock(
                        summary = segment.summary,
                        contentMarkdown = segment.content,
                        textColor = textColor,
                        imageReferer = imageReferer,
                        onImageClick = onImageClick,
                        highlightKeyword = highlightKeyword,
                        onLinkClicked = handleLink
                    )
                }

                else -> {}
            }
        }
    }
    footnoteDialog?.let { (number, content) ->
        AlertDialog(
            onDismissRequest = { footnoteDialog = null },
            title = { Text("脚注 $number") },
            text = {
                MarkdownText(
                    markdown = content,
                    enableTextSelection = false,
                    persistRenderState = true
                )
            },
            confirmButton = {
                TextButton(onClick = { footnoteDialog = null }) {
                    Text("关闭")
                }
            }
        )
    }
    }
}

private val LocalMarkdownFootnotes = staticCompositionLocalOf<MarkdownFootnoteNotes?> { null }

@Composable
private fun MarkdownBlockquote(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val barColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
    val paddingVertical = 6.dp
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
            .drawBehind {
                val barWidth = 3.dp.toPx()
                val barLeft = 6.dp.toPx()
                val verticalInset = paddingVertical.toPx()
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(barLeft, verticalInset),
                    size = Size(barWidth, (size.height - verticalInset * 2).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(barWidth / 2f)
                )
            }
            .padding(start = 23.dp, end = 10.dp, top = paddingVertical, bottom = paddingVertical)
    ) {
        content()
    }
}

@Composable
private fun MarkdownTextRun(
    content: String,
    latexConfig: LatexConfig,
    latexEnabled: Boolean,
    highlightKeyword: String,
    persistRenderState: Boolean,
    enableTextSelection: Boolean,
    onLinkClicked: (String) -> Unit
) {
    val allowSelectionForThisRun =
        enableTextSelection && !MarkdownRendererCache.shouldDisableSelectionForPerformance(content)
    val maybeSelection: @Composable (@Composable () -> Unit) -> Unit = { body ->
        if (allowSelectionForThisRun) {
            SelectionContainer { body() }
        } else {
            body()
        }
    }

    if (!latexEnabled || (content.startsWith('|') && content.lineSequence().drop(1).firstOrNull()?.let(::isPipeTableSeparator) == true)) {
        val highlightedMarkdown = MarkdownRendererCache.getHighlightedMarkdown(
            content,
            highlightKeyword
        )
        maybeSelection {
            Box {
                MarkdownText(
                    markdown = highlightedMarkdown,
                    onLinkClicked = onLinkClicked,
                    persistRenderState = persistRenderState
                )
            }
        }
        return
    }

    val latexSegments = MarkdownRendererCache.getLatexSegments(content)
    if (latexSegments.size == 1 && latexSegments.first() is MarkdownInlineSegment.Markdown) {
        val highlightedMarkdown = MarkdownRendererCache.getHighlightedMarkdown(
            content,
            highlightKeyword
        )
        maybeSelection {
            Box {
                MarkdownText(
                    markdown = highlightedMarkdown,
                    onLinkClicked = onLinkClicked,
                    persistRenderState = persistRenderState
                )
            }
        }
        return
    }

    val onlyInlineLatex = latexSegments.none { it is MarkdownInlineSegment.LatexBlock }
    if (onlyInlineLatex) {
        InlineMarkdownWithLatex(
            segments = latexSegments,
            latexConfig = latexConfig,
            highlightKeyword = highlightKeyword,
            enableTextSelection = enableTextSelection,
            onLinkClicked = onLinkClicked
        )
        return
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        latexSegments.forEach { segment ->
            when (segment) {
                is MarkdownInlineSegment.Markdown -> {
                    if (segment.content.isNotBlank()) {
                        val highlightedMarkdown = MarkdownRendererCache.getHighlightedMarkdown(
                            segment.content,
                            highlightKeyword
                        )
                        maybeSelection {
                            MarkdownText(
                                markdown = highlightedMarkdown,
                                onLinkClicked = onLinkClicked,
                                persistRenderState = persistRenderState
                            )
                        }
                    }
                }

                is MarkdownInlineSegment.LatexInline -> {
                    LatexInlineText(
                        latex = segment.content,
                        latexConfig = latexConfig
                    )
                }

                is MarkdownInlineSegment.LatexBlock -> {
                    LatexAutoWrap(
                        latex = segment.content,
                        modifier = Modifier.fillMaxWidth(),
                        config = latexConfig
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownText(
    markdown: String,
    onLinkClicked: (String) -> Unit,
    persistRenderState: Boolean,
    modifier: Modifier = Modifier
) {
    val uriHandler = remember(onLinkClicked) {
        object : UriHandler {
            override fun openUri(uri: String) {
                onLinkClicked(uri)
            }
        }
    }
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
        lineHeight = 22.sp
    )
    val typography = markdownTypography(
        h1 = MaterialTheme.typography.headlineMedium.copy(
            fontWeight = FontWeight.Bold,
            lineHeight = 34.sp
        ),
        h2 = MaterialTheme.typography.headlineSmall.copy(
            fontWeight = FontWeight.Bold,
            lineHeight = 30.sp
        ),
        h3 = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            lineHeight = 24.sp
        ),
        h4 = MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.Bold,
            lineHeight = 22.sp
        ),
        h5 = MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.Bold,
            lineHeight = 22.sp
        ),
        h6 = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.Bold,
            lineHeight = 20.sp
        ),
        text = bodyStyle,
        paragraph = bodyStyle,
        ordered = bodyStyle,
        bullet = bodyStyle,
        list = bodyStyle,
        quote = bodyStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
        code = MaterialTheme.typography.bodySmall.copy(
            fontFamily = FontFamily.Monospace,
            lineHeight = 20.sp
        ),
        inlineCode = bodyStyle.copy(fontFamily = FontFamily.Monospace),
        textLink = TextLinkStyles(
            style = SpanStyle(
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
                textDecoration = TextDecoration.Underline
            )
        ),
        table = bodyStyle
    )
    val annotator = markdownAnnotator(
        config = markdownAnnotatorConfig(eolAsNewLine = true)
    )
    val flavour = remember { GFMFlavourDescriptor() }
    val parser = remember(flavour) { MarkdownParser(flavour) }
    val referenceLinkHandler = remember { PersistentReferenceLinkHandler() }
    val components = remember { compatibleMarkdownComponents() }
    CompositionLocalProvider(
        LocalUriHandler provides uriHandler
    ) {
        if (persistRenderState) {
            val markdownState = rememberPersistentMarkdownState(
                content = markdown,
                flavour = flavour,
                parser = parser,
                referenceLinkHandler = referenceLinkHandler
            )
            Markdown(
                markdownState = markdownState,
                modifier = modifier,
                typography = typography,
                annotator = annotator,
                components = components
            )
        } else {
            val markdownState = rememberMarkdownState(
                content = markdown,
                lookupLinks = true,
                retainState = false,
                flavour = flavour,
                parser = parser,
                referenceLinkHandler = referenceLinkHandler,
                immediate = true
            )
            Markdown(
                markdownState = markdownState,
                modifier = modifier,
                typography = typography,
                annotator = annotator,
                components = components
            )
        }
    }
}

@Composable
private fun rememberStreamingMarkdown(markdown: String): String {
    var lastNonBlankMarkdown by remember { mutableStateOf(markdown.takeIf { it.isNotBlank() }.orEmpty()) }
    var renderedMarkdown by remember { mutableStateOf(lastNonBlankMarkdown) }
    var lastRenderTimeMillis by remember { mutableLongStateOf(0L) }

    LaunchedEffect(markdown) {
        if (markdown.isNotBlank()) {
            lastNonBlankMarkdown = markdown
            val now = System.currentTimeMillis()
            val elapsed = now - lastRenderTimeMillis
            if (renderedMarkdown.isBlank() || elapsed >= STREAMING_MARKDOWN_FRAME_MS) {
                renderedMarkdown = markdown
                lastRenderTimeMillis = now
            } else {
                delay((STREAMING_MARKDOWN_FRAME_MS - elapsed).milliseconds)
                renderedMarkdown = lastNonBlankMarkdown
                lastRenderTimeMillis = System.currentTimeMillis()
            }
        } else if (lastNonBlankMarkdown.isNotBlank()) {
            renderedMarkdown = lastNonBlankMarkdown
        }
    }

    return renderedMarkdown.ifBlank { markdown }
}

private const val STREAMING_MARKDOWN_FRAME_MS = 50L

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineMarkdownWithLatex(
    segments: List<MarkdownInlineSegment>,
    latexConfig: LatexConfig,
    highlightKeyword: String,
    enableTextSelection: Boolean,
    onLinkClicked: (String) -> Unit
) {
    val lines = remember(segments) { splitInlineSegmentsByLine(segments) }
    val maybeSelection: @Composable (@Composable () -> Unit) -> Unit = { body ->
        if (enableTextSelection) {
            SelectionContainer { body() }
        } else {
            body()
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        lines.forEach { line ->
            if (line.isEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
            } else {
                FlowRow {
                    line.forEach { segment ->
                        when (segment) {
                            is MarkdownInlineSegment.Markdown -> {
                                if (segment.content.isNotEmpty()) {
                                    val highlighted = remember(segment.content, highlightKeyword) {
                                        MarkdownRendererCache.getHighlightedMarkdown(
                                            segment.content,
                                            highlightKeyword
                                        )
                                    }
                                    maybeSelection {
                                        MarkdownText(
                                            markdown = highlighted,
                                            onLinkClicked = onLinkClicked,
                                            persistRenderState = true,
                                            modifier = Modifier.wrapContentWidth()
                                        )
                                    }
                                }
                            }

                            is MarkdownInlineSegment.LatexInline -> {
                                LatexInlineText(
                                    latex = segment.content,
                                    latexConfig = latexConfig
                                )
                            }

                            is MarkdownInlineSegment.LatexBlock -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LatexInlineText(
    latex: String,
    latexConfig: LatexConfig
) {
    val density = LocalDensity.current
    val measurer = rememberLatexMeasurer(latexConfig)
    val dimensions = remember(latex, latexConfig) {
        runCatching { measurer.measure(latex, latexConfig) }.getOrNull()
    }

    if (dimensions == null) {
        Latex(
            latex = latex,
            config = latexConfig
        )
        return
    }

    val inlineContentId = remember(latex) { "latex_inline_$latex" }
    val annotated = remember(inlineContentId) {
        buildAnnotatedString {
            appendInlineContent(inlineContentId, "[latex]")
        }
    }
    val inlineContent = remember(inlineContentId, dimensions, latex, latexConfig, density) {
        mapOf(
            inlineContentId to InlineTextContent(
                Placeholder(
                    width = with(density) { dimensions.widthPx.toDp().toSp() },
                    height = with(density) { dimensions.heightPx.toDp().toSp() },
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                Latex(
                    latex = latex,
                    config = latexConfig
                )
            }
        )
    }

    BasicText(
        text = annotated,
        inlineContent = inlineContent
    )
}

@Composable
private fun rememberPersistentMarkdownState(
    content: String,
    flavour: GFMFlavourDescriptor,
    parser: MarkdownParser,
    referenceLinkHandler: ReferenceLinkHandler
): MarkdownState {
    val cachedState = remember(content) {
        MarkdownRendererCache.getMarkdownState(
            content = content
        )
    }
    if (cachedState != null) {
        return cachedState
    }

    val state = rememberMarkdownState(
        content = content,
        lookupLinks = true,
        retainState = true,
        flavour = flavour,
        parser = parser,
        referenceLinkHandler = referenceLinkHandler,
        immediate = true
    )
    MarkdownRendererCache.putMarkdownState(content, state)
    return state
}

@Composable
private fun MarkdownInlineImage(
    url: String,
    alt: String?,
    imageReferer: String?,
    onClick: (String) -> Unit
) {
    val context = LocalContext.current

    val imageRequest = remember(url, imageReferer) {
        ImageRequest.Builder(context)
            .data(url)
            .apply {
                imageReferer?.let { setHeader("Referer", it) }
                setHeader("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36")
                crossfade(true)
            }
            .build()
    }

    AsyncImage(
        model = imageRequest,
        contentDescription = alt ?: "Markdown图片",
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick(url) },
        contentScale = ContentScale.FillWidth
    )
}

@Composable
private fun CodeBlockComponent(
    code: String,
    language: String?,
    enableTextSelection: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val highlightEnabled by UiState.codeHighlightEnabled
    val showLineNumbers by UiState.codeShowLineNumbers
    val showDownloadButton by UiState.codeShowDownloadButton
    val collapsibleEnabled by UiState.codeCollapsibleEnabled
    val autoCollapseThreshold by UiState.codeAutoCollapseLines

    var copied by remember(code) { mutableStateOf(false) }
    var downloaded by remember(code) { mutableStateOf(false) }
    var savingDownload by remember(code) { mutableStateOf(false) }
    var showFullScreenPreview by remember(code, language) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }
    LaunchedEffect(downloaded) {
        if (downloaded) {
            delay(1800)
            downloaded = false
        }
    }

    val codeOptions = remember(language) { parseMarkdownCodeOptions(language) }
    val codeLines = remember(code) { CodeBlockRenderCache.getOrParseLines(code) }
    val hasHorizontalOverflow by remember(scrollState) {
        derivedStateOf { scrollState.maxValue > 0 }
    }

    val effectiveCollapsedLimit = remember(codeOptions.collapsedLines, collapsibleEnabled, autoCollapseThreshold, codeLines.size) {
        codeOptions.collapsedLines
            ?: if (collapsibleEnabled && autoCollapseThreshold > 0 && codeLines.size > autoCollapseThreshold) {
                autoCollapseThreshold
            } else {
                null
            }
    }

    var expandedFromLimit by remember(code, language, effectiveCollapsedLimit) { mutableStateOf(false) }
    var manuallyCollapsed by remember(code, language) { mutableStateOf(false) }

    LaunchedEffect(collapsibleEnabled) {
        if (!collapsibleEnabled) {
            manuallyCollapsed = false
        }
    }

    val isPartiallyCollapsed = !manuallyCollapsed && !expandedFromLimit &&
        effectiveCollapsedLimit != null && codeLines.size > effectiveCollapsedLimit

    val visibleLines = remember(manuallyCollapsed, isPartiallyCollapsed, effectiveCollapsedLimit, codeLines) {
        when {
            manuallyCollapsed -> emptyList()
            isPartiallyCollapsed && effectiveCollapsedLimit != null -> codeLines.take(effectiveCollapsedLimit)
            else -> codeLines
        }
    }

    val detectedLang = remember(codeOptions.language, code) {
        CodeSyntaxHighlighter.normalizeLanguage(codeOptions.language, code)
    }
    val languageLabel = remember(codeOptions.title, codeOptions.language, detectedLang) {
        codeOptions.title
            ?: codeOptions.language?.takeIf { it.isNotBlank() }
            ?: detectedLang.takeIf { it.isNotBlank() }
            ?: "代码"
    }
    val lineCount = remember(codeLines) { if (code.isEmpty()) 0 else codeLines.size }
    val shape = RoundedCornerShape(16.dp)
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val containerModifier = Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), shape)
        .let { base ->
            // Skip animateContentSize on huge blocks to eliminate layout thrashing
            if (lineCount <= 80) base.animateContentSize() else base
        }

    Column(modifier = containerModifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(start = 14.dp, end = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = languageLabel,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = if (manuallyCollapsed) "已折叠 ($lineCount 行)" else "$lineCount 行",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.padding(end = 2.dp)
            )

            if (code.isNotEmpty()) {
                IconButton(
                    onClick = { showFullScreenPreview = true }
                ) {
                    Icon(
                        imageVector = AppIcons.Fullscreen,
                        contentDescription = "全屏预览代码",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (collapsibleEnabled && lineCount > 1) {
                IconButton(
                    onClick = {
                        if (manuallyCollapsed) {
                            manuallyCollapsed = false
                            expandedFromLimit = true
                        } else if (isPartiallyCollapsed) {
                            expandedFromLimit = true
                        } else {
                            manuallyCollapsed = true
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (manuallyCollapsed || isPartiallyCollapsed) {
                            AppIcons.ExpandMore
                        } else {
                            AppIcons.ExpandLess
                        },
                        contentDescription = if (manuallyCollapsed || isPartiallyCollapsed) "展开代码块" else "折叠代码块",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (showDownloadButton && code.isNotEmpty()) {
                IconButton(
                    enabled = !savingDownload,
                    onClick = {
                        if (savingDownload) return@IconButton
                        savingDownload = true
                        scope.launch {
                            val result = CodeBlockDownloadHelper.saveCodeBlock(
                                context = context,
                                code = code,
                                language = codeOptions.language ?: detectedLang,
                                title = codeOptions.title
                            )
                            savingDownload = false
                            result.onSuccess { savedFileName ->
                                downloaded = true
                                Toast.makeText(
                                    context,
                                    "已保存为 $savedFileName (Download/Murexide)",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: "保存代码文件失败",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (downloaded) AppIcons.Check else AppIcons.Download,
                        contentDescription = "下载代码文件",
                        tint = if (downloaded) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            TextButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
                    copied = true
                }
            ) {
                Icon(
                    imageVector = if (copied) AppIcons.Check else AppIcons.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (copied) "已复制" else "复制", style = MaterialTheme.typography.labelMedium)
            }
        }

        if (!manuallyCollapsed) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )
            val lineHighlightColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
            val errorColor = MaterialTheme.colorScheme.errorContainer
            val warningBgColor = if (isDarkTheme) Color(0x44FFB74D) else Color(0xFFFFE0A0)
            val addedBgColor = if (isDarkTheme) Color(0x3866BB6A) else Color(0xFFB9E8C4)
            val textColor = MaterialTheme.colorScheme.onSurface

            val plainVisibleCode = remember(visibleLines) {
                buildString {
                    visibleLines.forEachIndexed { idx, line ->
                        if (idx > 0) append('\n')
                        append(line.text)
                    }
                }
            }
            val allLinesHasFocus = remember(codeLines) {
                codeLines.any { "focus" in it.notation }
            }

            val annotatedChunks by rememberAsyncHighlightedCodeChunks(
                plainVisibleCode = plainVisibleCode,
                visibleLines = visibleLines,
                allLinesHasFocus = allLinesHasFocus,
                codeOptions = codeOptions,
                highlightEnabled = highlightEnabled,
                isDarkTheme = isDarkTheme,
                detectedLang = detectedLang,
                lineHighlightColor = lineHighlightColor,
                errorColor = errorColor,
                warningBgColor = warningBgColor,
                addedBgColor = addedBgColor,
                textColor = textColor
            )

            val codeTextStyle = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 21.sp,
                letterSpacing = 0.sp
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                if (showLineNumbers && visibleLines.isNotEmpty()) {
                    val gutterDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    val lineNumberChunks = remember(visibleLines.size) {
                        (1..visibleLines.size).chunked(CODE_INLINE_CHUNK_LINES).map { nums ->
                            nums.joinToString("\n")
                        }
                    }
                    Column(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f))
                            .drawBehind {
                                val strokeWidth = 1.dp.toPx()
                                drawLine(
                                    color = gutterDividerColor,
                                    start = Offset(size.width - strokeWidth / 2f, 0f),
                                    end = Offset(size.width - strokeWidth / 2f, size.height),
                                    strokeWidth = strokeWidth
                                )
                            }
                            .padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 14.dp)
                    ) {
                        lineNumberChunks.forEach { numsText ->
                            Text(
                                text = numsText,
                                style = codeTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f),
                                textAlign = TextAlign.End,
                                softWrap = false,
                                modifier = Modifier.align(Alignment.End)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    val codeBody: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(scrollState)
                                .padding(
                                    start = if (showLineNumbers) 12.dp else 16.dp,
                                    end = 16.dp,
                                    top = 14.dp,
                                    bottom = 14.dp
                                )
                        ) {
                            annotatedChunks.forEach { chunk ->
                                Text(
                                    text = chunk,
                                    style = codeTextStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    if (enableTextSelection) SelectionContainer { codeBody() } else codeBody()
                }
            }

            if (effectiveCollapsedLimit != null && codeLines.size > effectiveCollapsedLimit) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { expandedFromLimit = !expandedFromLimit }) {
                        Icon(
                            imageVector = if (expandedFromLimit) AppIcons.ExpandLess else AppIcons.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (expandedFromLimit) "收起至 $effectiveCollapsedLimit 行"
                            else "展开全部 ${codeLines.size} 行"
                        )
                    }
                    if (!expandedFromLimit && codeLines.size > 120) {
                        TextButton(onClick = { showFullScreenPreview = true }) {
                            Icon(
                                imageVector = AppIcons.Fullscreen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("全屏浏览")
                        }
                    }
                }
            }

            if (hasHorizontalOverflow) {
                androidx.compose.foundation.Canvas(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(3.dp)
                ) {
                    val viewport = size.width
                    val scrollRange = scrollState.maxValue
                    if (viewport <= 0f || scrollRange <= 0) return@Canvas
                    val total = viewport + scrollRange
                    val thumbWidth = (viewport * viewport / total)
                        .coerceIn(12.dp.toPx().coerceAtMost(viewport), viewport)
                    val left = (viewport - thumbWidth) * scrollState.value.coerceIn(0, scrollRange) / scrollRange
                    drawRoundRect(
                        color = Color.Gray.copy(alpha = 0.35f),
                        topLeft = Offset(left, 0f),
                        size = Size(thumbWidth, size.height),
                        cornerRadius = CornerRadius(size.height / 2)
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showFullScreenPreview) {
        CodeBlockFullScreenDialog(
            code = code,
            codeLines = codeLines,
            codeOptions = codeOptions,
            languageLabel = languageLabel,
            detectedLang = detectedLang,
            highlightEnabled = highlightEnabled,
            showLineNumbersInitial = showLineNumbers,
            showDownloadButton = showDownloadButton,
            isDarkTheme = isDarkTheme,
            onDismiss = { showFullScreenPreview = false }
        )
    }
}

private sealed interface MarkdownSegment {
    data class Text(val content: String) : MarkdownSegment
    data class Image(
        val url: String,
        val alt: String?,
        val linkUrl: String? = null
    ) : MarkdownSegment
    data class Blockquote(val content: String) : MarkdownSegment
    data class HtmlTable(val content: String) : MarkdownSegment
    data class HtmlBlock(val content: String) : MarkdownSegment
    data class CodeBlock(val code: String, val language: String?) : MarkdownSegment
    data class Details(val summary: String, val content: String) : MarkdownSegment
}

private sealed interface MarkdownInlineSegment {
    data class Markdown(val content: String) : MarkdownInlineSegment
    data class LatexInline(val content: String) : MarkdownInlineSegment
    data class LatexBlock(val content: String) : MarkdownInlineSegment
}

private object MarkdownRendererCache {
    private const val SEGMENT_CACHE_SIZE = 256
    private const val NORMALIZED_MARKDOWN_CACHE_SIZE = 256
    private const val TASK_RUN_CACHE_SIZE = 512
    private const val HIGHLIGHT_CACHE_SIZE = 1024
    private const val DETAILS_STATE_CACHE_SIZE = 256
    private const val LATEX_SEGMENT_CACHE_SIZE = 1024
    private const val FOOTNOTE_NOTES_CACHE_SIZE = 256
    private const val MARKDOWN_STATE_CACHE_SIZE = 64
    private const val MARKDOWN_RENDER_BLOCK_CACHE_SIZE = 256

    private val normalizedMarkdownCache = createLruCache<String, String>(NORMALIZED_MARKDOWN_CACHE_SIZE)
    private val segmentCache = createLruCache<String, List<MarkdownSegment>>(SEGMENT_CACHE_SIZE)
    private val taskRunsCache = createLruCache<String, List<TaskRun>>(TASK_RUN_CACHE_SIZE)
    private val highlightedMarkdownCache = createLruCache<String, String>(HIGHLIGHT_CACHE_SIZE)
    private val detailsExpandedCache = createLruCache<String, Boolean>(DETAILS_STATE_CACHE_SIZE)
    private val latexSegmentsCache = createLruCache<String, List<MarkdownInlineSegment>>(LATEX_SEGMENT_CACHE_SIZE)
    private val footnoteNotesCache = createLruCache<String, Map<Int, String>>(FOOTNOTE_NOTES_CACHE_SIZE)
    private val markdownStateCache = createLruCache<String, MarkdownState>(MARKDOWN_STATE_CACHE_SIZE)
    private val markdownRenderBlockCache = createLruCache<String, List<String>>(MARKDOWN_RENDER_BLOCK_CACHE_SIZE)

    fun getNormalizedMarkdown(markdown: String): String = normalizedMarkdownCache.cached(markdown) {
        val (footnoteMarkdown, footnotes) = normalizeMarkdownFootnotes(markdown)
        synchronized(footnoteNotesCache) {
            footnoteNotesCache[markdown] = footnotes.notes
        }
        processTaskLists(
            normalizeLoosePipeTables(
                normalizeHeadingSpacing(
                    normalizeSingleTildeStrikethrough(
                        normalizeHtmlParagraphs(footnoteMarkdown)
                    )
                )
            )
        )
    }

    fun getFootnoteNotes(markdown: String): Map<Int, String> = synchronized(footnoteNotesCache) {
        footnoteNotesCache[markdown] ?: emptyMap()
    }

    fun getSegments(markdown: String): List<MarkdownSegment> = segmentCache.cached(markdown) {
        parseMarkdownSegments(markdown)
    }

    fun getTaskRuns(content: String): List<TaskRun> = taskRunsCache.cached(content) {
        splitTaskRuns(content)
    }

    fun getMarkdownRenderBlocks(content: String): List<String> = markdownRenderBlockCache.cached(content) {
        splitLinkHeavyMarkdownBlocks(content)
    }

    fun shouldDisableSelectionForPerformance(content: String): Boolean {
        return isLinkHeavyMarkdown(content)
    }

    fun getHighlightedMarkdown(content: String, keyword: String): String {
        if (keyword.isBlank() || content.isBlank()) return content
        return highlightedMarkdownCache.cached(content + "\u0000" + keyword.lowercase()) {
            injectHighlightMark(content, keyword)
        }
    }

    fun getLatexSegments(content: String): List<MarkdownInlineSegment> = latexSegmentsCache.cached(content) {
        splitLatexSegments(content)
    }

    fun getMarkdownState(
        content: String
    ): MarkdownState? = synchronized(markdownStateCache) {
        markdownStateCache[content]
    }

    fun putMarkdownState(content: String, state: MarkdownState) {
        synchronized(markdownStateCache) {
            markdownStateCache[content] = state
        }
    }

    fun getDetailsExpanded(key: String): Boolean = synchronized(detailsExpandedCache) {
        detailsExpandedCache[key] ?: false
    }

    fun setDetailsExpanded(key: String, expanded: Boolean) {
        synchronized(detailsExpandedCache) {
            detailsExpandedCache[key] = expanded
        }
    }
}

private class PersistentReferenceLinkHandler : ReferenceLinkHandler {
    private val links = Collections.synchronizedMap(mutableMapOf<String, String>())

    override fun store(label: String, destination: String?) {
        if (destination == null) {
            links.remove(label)
        } else {
            links[label] = destination
        }
    }

    override fun find(label: String): String {
        return links[label].orEmpty()
    }
}

private fun <K, V> createLruCache(maxSize: Int): MutableMap<K, V> =
    Collections.synchronizedMap(
        object : LinkedHashMap<K, V>(maxSize, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                return size > maxSize
            }
        }
    )

private inline fun <K, V> MutableMap<K, V>.cached(key: K, valueProvider: () -> V): V {
    synchronized(this) {
        if (containsKey(key)) {
            @Suppress("UNCHECKED_CAST")
            return this[key] as V
        }
    }
    val computed = valueProvider()
    synchronized(this) {
        if (containsKey(key)) {
            @Suppress("UNCHECKED_CAST")
            return this[key] as V
        }
        this[key] = computed
    }
    return computed
}

private fun parseMarkdownSegments(markdown: String): List<MarkdownSegment> {
    val segments = mutableListOf<MarkdownSegment>()
    val lines = markdown.lines()
    var i = 0

    while (i < lines.size) {
        if (lines[i].trim().startsWith("```")) {
            val firstLine = lines[i].trim()
            val language = firstLine.substring(3).trim().ifBlank { null }
            i++

            val codeLines = mutableListOf<String>()
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }

            if (i < lines.size) {
                i++
            }

            val code = codeLines.joinToString("\n")
            segments += MarkdownSegment.CodeBlock(code, language)
        }
        else {
            val detailsBlock = extractDetailsBlock(lines, i)
            if (detailsBlock != null) {
                detailsBlock.prefix
                    ?.takeIf { it.isNotBlank() }
                    ?.let { extractImagesFromContent(it, segments) }
                segments += MarkdownSegment.Details(
                    summary = detailsBlock.summary,
                    content = detailsBlock.content
                )
                detailsBlock.suffix
                    ?.takeIf { it.isNotBlank() }
                    ?.let { extractImagesFromContent(it, segments) }
                i = detailsBlock.nextIndex
                continue
            }

            val htmlTableBlock = extractHtmlTableBlock(lines, i)
            if (htmlTableBlock != null) {
                htmlTableBlock.prefix
                    ?.takeIf { it.isNotBlank() }
                    ?.let { extractImagesFromContent(it, segments) }
                segments += MarkdownSegment.HtmlTable(htmlTableBlock.table)
                htmlTableBlock.suffix
                    ?.takeIf { it.isNotBlank() }
                    ?.let { extractImagesFromContent(it, segments) }
                i = htmlTableBlock.nextIndex
                continue
            }

            val htmlDivBlock = extractHtmlDivBlock(lines, i)
            if (htmlDivBlock != null) {
                htmlDivBlock.prefix
                    ?.takeIf { it.isNotBlank() }
                    ?.let { extractImagesFromContent(it, segments) }
                segments += MarkdownSegment.HtmlBlock(htmlDivBlock.html)
                htmlDivBlock.suffix
                    ?.takeIf { it.isNotBlank() }
                    ?.let { extractImagesFromContent(it, segments) }
                i = htmlDivBlock.nextIndex
                continue
            }

            val blockquoteBlock = extractBlockquoteBlock(lines, i)
            if (blockquoteBlock != null) {
                segments += MarkdownSegment.Blockquote(blockquoteBlock.content)
                i = blockquoteBlock.nextIndex
                continue
            }

            val contentStart = i
            while (i < lines.size &&
                !lines[i].trim().startsWith("```") &&
                extractDetailsBlock(lines, i) == null &&
                extractHtmlTableBlock(lines, i) == null &&
                extractHtmlDivBlock(lines, i) == null &&
                extractBlockquoteBlock(lines, i) == null) {
                i++
            }

            val content = lines.subList(contentStart, i).joinToString("\n")
            if (content.isNotBlank()) {
                extractImagesFromContent(content, segments)
            }
        }
    }

    if (segments.isEmpty()) {
        segments += MarkdownSegment.Text(processLineBreaks(markdown))
    }

    return segments
}

private data class MarkdownBlockquoteBlock(
    val content: String,
    val nextIndex: Int
)

private val blockquoteLineRegex = Regex("^\\s*>\\s?")
private val orderedListItemRegex = Regex("^\\d+\\..*")
private val markdownH1Regex = Regex("^\\s{0,3}#\\s+.+$")
private val detailsTagRegex = Regex("<details\\b[^>]*>|</details\\s*>", RegexOption.IGNORE_CASE)

private fun extractBlockquoteBlock(lines: List<String>, startIndex: Int): MarkdownBlockquoteBlock? {
    val firstLine = lines.getOrNull(startIndex) ?: return null
    if (!blockquoteLineRegex.containsMatchIn(firstLine)) return null

    val contentLines = mutableListOf<String>()
    var i = startIndex
    while (i < lines.size) {
        val line = lines[i]
        val match = blockquoteLineRegex.find(line)
        if (match == null) break
        contentLines += line.substring(match.range.last + 1)
        i++
    }

    if (contentLines.isEmpty()) return null

    return MarkdownBlockquoteBlock(
        content = contentLines.joinToString("\n"),
        nextIndex = i
    )
}

private data class MarkdownDetailsBlock(
    val summary: String,
    val content: String,
    val prefix: String?,
    val suffix: String?,
    val nextIndex: Int
)

private fun extractDetailsBlock(lines: List<String>, startIndex: Int): MarkdownDetailsBlock? {
    val startLine = lines.getOrNull(startIndex) ?: return null
    val detailsStart = startLine.indexOf("<details", ignoreCase = true)
    if (detailsStart == -1) return null

    val prefix = startLine.substring(0, detailsStart)
        .trimEnd()
        .takeIf { it.isNotBlank() }

    val buffer = StringBuilder()
    var index = startIndex
    var scanFrom = 0
    var depth = 0
    var summary: String? = null
    var contentStartInBuffer = -1
    var closingStart = -1
    var closingEnd = -1

    while (true) {
        if (index == startIndex) {
            buffer.append(startLine.substring(detailsStart))
        } else {
            buffer.append('\n').append(lines[index])
        }

        if (summary == null) {
            val summaryStart = buffer.indexOf("<summary", ignoreCase = true)
            if (summaryStart != -1) {
                val summaryOpenEnd = buffer.indexOf(">", summaryStart, ignoreCase = true)
                if (summaryOpenEnd != -1) {
                    val summaryClose = buffer.indexOf("</summary>", summaryOpenEnd, ignoreCase = true)
                    if (summaryClose != -1) {
                        summary = buffer.substring(summaryOpenEnd + 1, summaryClose).trim()
                        contentStartInBuffer = summaryClose + "</summary>".length
                    }
                }
            }
        }

        var searchFrom = scanFrom
        while (true) {
            val match = detailsTagRegex.find(buffer, searchFrom) ?: break
            searchFrom = match.range.last + 1
            if (match.value.startsWith("</", ignoreCase = true)) {
                depth--
                if (depth <= 0) {
                    closingStart = match.range.first
                    closingEnd = match.range.last + 1
                    break
                }
            } else {
                depth++
            }
        }
        scanFrom = searchFrom

        if (closingStart != -1) {
            val openingTagEnd = buffer.indexOf('>').let { if (it >= 0) it + 1 else 0 }
            val contentStart = if (contentStartInBuffer in 0..closingStart) {
                contentStartInBuffer
            } else {
                openingTagEnd.coerceAtMost(closingStart)
            }
            val rawContent = buffer.substring(contentStart, closingStart)
            val suffix = buffer.substring(closingEnd)
                .trimStart('\n')
                .takeIf { it.isNotBlank() }

            return MarkdownDetailsBlock(
                summary = summary?.takeIf { it.isNotBlank() } ?: "详情",
                content = rawContent.trim('\n', ' ', '\t'),
                prefix = prefix,
                suffix = suffix,
                nextIndex = index + 1
            )
        }

        if (index + 1 >= lines.size) break
        index++
    }

    return null
}

@Composable
private fun MarkdownDetailsBlock(
    summary: String,
    contentMarkdown: String,
    textColor: Color,
    imageReferer: String?,
    onImageClick: ((String) -> Unit)?,
    highlightKeyword: String,
    onLinkClicked: (String) -> Unit
) {
    val detailsCacheKey = remember(summary, contentMarkdown) {
        summary + "\u0000" + contentMarkdown
    }
    val summaryMarkdown = remember(summary) { normalizeDetailsSummary(summary) }
    var expanded by remember(detailsCacheKey) {
        mutableStateOf(MarkdownRendererCache.getDetailsExpanded(detailsCacheKey))
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
            .clickable {
                expanded = !expanded
                MarkdownRendererCache.setDetailsExpanded(detailsCacheKey, expanded)
            }
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MarkdownText(
                markdown = summaryMarkdown,
                onLinkClicked = onLinkClicked,
                persistRenderState = true,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) AppIcons.KeyboardArrowUp else AppIcons.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (expanded && contentMarkdown.isNotBlank()) {
            Box(modifier = Modifier.padding(top = 10.dp)) {
                MarkdownText(
                    markdown = contentMarkdown,
                    textColor = textColor,
                    backgroundColor = Color.Transparent,
                    imageReferer = imageReferer,
                    onImageClick = onImageClick,
                    highlightKeyword = highlightKeyword
                )
            }
        }
    }
}

private fun normalizeDetailsSummary(summary: String): String =
    summary.lines().joinToString("\n") { line ->
        val trimmed = line.trim()
        if (trimmed.isBlank()) {
            ""
        } else {
            strippedHeading(trimmed)
                .replace(Regex("^(\\d+)\\.\\s+")) { match ->
                    match.groupValues[1] + "\\. "
                }
                .replace(Regex("^([-+*])\\s+")) { match ->
                    "\\" + match.groupValues[1] + " "
                }
        }
    }.trim()

private fun strippedHeading(line: String): String =
    line.replace(Regex("^#{1,6}\\s+"), "")

private fun openMarkdownLink(context: Context, url: String) {
    if (com.juhao.murexide.utils.UrlSchemeHandler.isYunhuScheme(url)) {
        com.juhao.murexide.utils.UrlSchemeHandler.handle(context, url)
        return
    }
    BrowserLauncher.open(context, url)
}

private fun injectHighlightMark(markdown: String, keyword: String): String {
    if (keyword.isBlank() || markdown.isBlank()) return markdown
    val pattern = Regex(Regex.escape(keyword), RegexOption.IGNORE_CASE)
    return pattern.replace(markdown) { match ->
        "`" + match.value + "`"
    }
}

private val imageRegex = Regex(
    "\\[!\\[([^]]*)]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)" +
            "|" +
            "!\\[([^]]*)]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)"
)

private fun extractImagesFromContent(content: String, segments: MutableList<MarkdownSegment>) {
    var lastIndex = 0
    var foundAnyImage = false

    imageRegex.findAll(content).forEach { match ->
        foundAnyImage = true
        val range = match.range
        if (range.first > lastIndex) {
            val textContent = content.substring(lastIndex, range.first)
            if (textContent.isNotBlank()) {
                segments += MarkdownSegment.Text(processLineBreaks(textContent))
            }
        }

        val linkedImageUrl = match.groupValues.getOrNull(2).orEmpty()
        if (linkedImageUrl.isNotBlank()) {
            segments += MarkdownSegment.Image(
                url = linkedImageUrl,
                alt = match.groupValues.getOrNull(1).orEmpty().ifBlank { null },
                linkUrl = match.groupValues.getOrNull(3).orEmpty().ifBlank { null }
            )
        } else {
            val url = match.groupValues.getOrNull(5).orEmpty()
            if (url.isNotBlank()) {
                segments += MarkdownSegment.Image(
                    url = url,
                    alt = match.groupValues.getOrNull(4).orEmpty().ifBlank { null }
                )
            }
        }

        lastIndex = range.last + 1
    }

    if (foundAnyImage && lastIndex < content.length) {
        val textContent = content.substring(lastIndex)
        if (textContent.isNotBlank()) {
            segments += MarkdownSegment.Text(processLineBreaks(textContent))
        }
    }

    if (!foundAnyImage && content.isNotBlank()) {
        segments += MarkdownSegment.Text(processLineBreaks(content))
    }
}

private data class HtmlTableBlock(
    val prefix: String?,
    val table: String,
    val suffix: String?,
    val nextIndex: Int
)

private data class HtmlDivBlock(
    val prefix: String?,
    val html: String,
    val suffix: String?,
    val nextIndex: Int
)

private fun extractHtmlTableBlock(lines: List<String>, startIndex: Int): HtmlTableBlock? {
    val startLine = lines.getOrNull(startIndex) ?: return null
    val tableStartIndexInLine = startLine.indexOfHtmlTableStart()
    if (tableStartIndexInLine == -1) return null

    val prefix = startLine.substring(0, tableStartIndexInLine)
    val tableBuilder = StringBuilder(startLine.substring(tableStartIndexInLine))
    var index = startIndex

    while (!tableBuilder.containsHtmlTableEnd() && index + 1 < lines.size) {
        index++
        tableBuilder.append('\n').append(lines[index])
    }

    if (!tableBuilder.containsHtmlTableEnd()) return null

    val tableContent = tableBuilder.toString()
    val tableEndMatch = htmlTableEndRegex.find(tableContent) ?: return null
    val tableEnd = tableEndMatch.range.last + 1

    return HtmlTableBlock(
        prefix = prefix,
        table = tableContent.substring(0, tableEnd),
        suffix = tableContent.substring(tableEnd),
        nextIndex = index + 1
    )
}

private fun extractHtmlDivBlock(lines: List<String>, startIndex: Int): HtmlDivBlock? {
    val startLine = lines.getOrNull(startIndex) ?: return null
    val startMatch = htmlDivStartRegex.find(startLine) ?: return null
    val startPos = startMatch.range.first

    val prefix = startLine.substring(0, startPos)
    val builder = StringBuilder(startLine.substring(startPos))
    var index = startIndex
    var depth = countRegexMatches(builder, htmlDivStartRegex) - countRegexMatches(builder, htmlDivEndRegex)

    while (depth > 0 && index + 1 < lines.size) {
        index++
        builder.append('\n').append(lines[index])
        depth = countRegexMatches(builder, htmlDivStartRegex) - countRegexMatches(builder, htmlDivEndRegex)
    }

    if (depth > 0) return null

    val htmlContent = builder.toString()
    val endMatch = htmlDivEndRegex.findAll(htmlContent).lastOrNull() ?: return null
    val endPos = endMatch.range.last + 1

    return HtmlDivBlock(
        prefix = prefix,
        html = htmlContent.substring(0, endPos),
        suffix = htmlContent.substring(endPos),
        nextIndex = index + 1
    )
}

private fun countRegexMatches(text: CharSequence, regex: Regex): Int = regex.findAll(text).count()

private val htmlTableStartRegex = Regex("<table\\b[^>]*>", setOf(RegexOption.IGNORE_CASE))
private val htmlTableEndRegex = Regex("</table>", setOf(RegexOption.IGNORE_CASE))
private val htmlDivStartRegex = Regex("<div\\b[^>]*>", setOf(RegexOption.IGNORE_CASE))
private val htmlDivEndRegex = Regex("</div>", setOf(RegexOption.IGNORE_CASE))
private val latexBlockRegex = Regex("(?s)(^|\\n)\\$\\$(.+?)\\$\\$(?=\\n|$)")
private val latexInlineRegex = Regex("(?<!\\\\)\\$(.+?)(?<!\\\\)\\$")

private fun String.indexOfHtmlTableStart(): Int {
    return htmlTableStartRegex.find(this)?.range?.first ?: -1
}

private fun CharSequence.containsHtmlTableEnd(): Boolean {
    return htmlTableEndRegex.containsMatchIn(this)
}

private fun processLineBreaks(text: String): String {
    val lines = text.lines()
    val result = mutableListOf<String>()

    var i = 0
    var inMathBlock = false
    while (i < lines.size) {
        val line = lines[i]
        val trimmedLine = line.trim()

        if (trimmedLine.isEmpty()) {
            result.add(line)
            i++
            continue
        }

        if (inMathBlock || trimmedLine.startsWith("$$") || trimmedLine.endsWith("$$")) {
            result.add(line)
            val delimiters = trimmedLine.split("$$").size - 1
            if (delimiters % 2 == 1) inMathBlock = !inMathBlock
            i++
            continue
        }

        val isSpecialLine = trimmedLine.startsWith("#") ||
                trimmedLine.startsWith("-") ||
                trimmedLine.startsWith("*") ||
                trimmedLine.startsWith("+") ||
                trimmedLine.startsWith(">") ||
                trimmedLine.startsWith("|") ||
                trimmedLine.startsWith("```") ||
                trimmedLine.matches(orderedListItemRegex) ||
                line.trimEnd().endsWith("  ")

        val nextLineIsSpecial = if (i + 1 < lines.size) {
            val nextTrimmed = lines[i + 1].trim()
            nextTrimmed.isEmpty() ||
                    nextTrimmed.startsWith("#") ||
                    nextTrimmed.startsWith("-") ||
                    nextTrimmed.startsWith("*") ||
                    nextTrimmed.startsWith("+") ||
                    nextTrimmed.startsWith(">") ||
                    nextTrimmed.startsWith("|") ||
                    nextTrimmed.startsWith("```") ||
                    nextTrimmed.matches(orderedListItemRegex)
        } else {
            true
        }

        if (!isSpecialLine && !nextLineIsSpecial) {
            result.add("$line  ")
        } else {
            result.add(line)
        }

        i++
    }

    return result.joinToString("\n")
}

private fun splitInlineSegmentsByLine(
    segments: List<MarkdownInlineSegment>
): List<List<MarkdownInlineSegment>> {
    if (segments.isEmpty()) return emptyList()

    val lines = mutableListOf<MutableList<MarkdownInlineSegment>>()
    var currentLine = mutableListOf<MarkdownInlineSegment>()

    fun flushLine() {
        lines += currentLine
        currentLine = mutableListOf()
    }

    segments.forEach { segment ->
        when (segment) {
            is MarkdownInlineSegment.Markdown -> {
                val parts = segment.content.split('\n')
                parts.forEachIndexed { index, part ->
                    val normalizedPart = part.removeSuffix("  ")
                    if (normalizedPart.isNotEmpty()) {
                        currentLine += MarkdownInlineSegment.Markdown(normalizedPart)
                    }
                    if (index != parts.lastIndex) {
                        flushLine()
                    }
                }
            }

            is MarkdownInlineSegment.LatexInline -> {
                currentLine += segment
            }

            is MarkdownInlineSegment.LatexBlock -> {
                currentLine += segment
            }
        }
    }

    lines += currentLine
    return lines
}

private fun splitLatexSegments(content: String): List<MarkdownInlineSegment> {
    if (!content.contains('$')) {
        return listOf(MarkdownInlineSegment.Markdown(content))
    }

    val segments = mutableListOf<MarkdownInlineSegment>()
    var currentIndex = 0

    latexBlockRegex.findAll(content).forEach { match ->
        val fullRange = match.range
        val blockPrefixLength = match.groups[1]?.value?.length ?: 0
        val contentStart = fullRange.first + blockPrefixLength

        if (contentStart > currentIndex) {
            val before = content.substring(currentIndex, contentStart)
            appendInlineLatexSegments(before, segments)
        }

        val latex = match.groups[2]?.value?.trim().orEmpty()
        if (latex.isNotBlank()) {
            segments += MarkdownInlineSegment.LatexBlock(latex)
        }

        currentIndex = fullRange.last + 1
    }

    if (currentIndex < content.length) {
        appendInlineLatexSegments(content.substring(currentIndex), segments)
    }

    if (segments.isEmpty()) {
        return listOf(MarkdownInlineSegment.Markdown(content))
    }

    return segments
}

private fun appendInlineLatexSegments(
    content: String,
    segments: MutableList<MarkdownInlineSegment>
) {
    if (content.isEmpty()) return
    if (!content.contains('$')) {
        segments += MarkdownInlineSegment.Markdown(content)
        return
    }

    var currentIndex = 0
    latexInlineRegex.findAll(content).forEach { match ->
        val range = match.range
        if (range.first > currentIndex) {
            val before = content.substring(currentIndex, range.first)
            if (before.isNotEmpty()) {
                segments += MarkdownInlineSegment.Markdown(before)
            }
        }

        val latex = match.groups[1]?.value?.trim().orEmpty()
        segments += if (latex.isNotBlank()) {
            MarkdownInlineSegment.LatexInline(latex)
        } else {
            MarkdownInlineSegment.Markdown(match.value)
        }

        currentIndex = range.last + 1
    }

    if (currentIndex < content.length) {
        val trailing = content.substring(currentIndex)
        if (trailing.isNotEmpty()) {
            segments += MarkdownInlineSegment.Markdown(trailing)
        }
    }

    if (segments.isEmpty()) {
        segments += MarkdownInlineSegment.Markdown(content)
    }
}

private fun processTaskLists(markdown: String): String {
    return markdown.lines().joinToString("\n") { line ->
        val trimmed = line.trimStart()
        when {
            trimmed.startsWith("- [x]") || trimmed.startsWith("- [X]") -> {
                val indent = line.takeWhile { it.isWhitespace() }
                val content = trimmed.substring(5).trim()
                "$indent☑ $content"
            }
            trimmed.startsWith("- [ ]") -> {
                val indent = line.takeWhile { it.isWhitespace() }
                val content = trimmed.substring(5).trim()
                "$indent☐ $content"
            }
            else -> line
        }
    }
}

private fun normalizeHeadingSpacing(markdown: String): String {
    val lines = markdown.lines()
    if (lines.isEmpty()) return markdown

    val output = mutableListOf<String>()
    var inFence = false
    for (index in lines.indices) {
        val line = lines[index]
        val trimmed = line.trimStart()

        if (trimmed.startsWith("```")) {
            inFence = !inFence
            output += line
            continue
        }

        if (!inFence && markdownH1Regex.matches(line)) {
            if (output.isNotEmpty() && output.last().isNotBlank()) {
                output += ""
            }
            output += line
            val next = lines.getOrNull(index + 1).orEmpty()
            if (next.isNotBlank()) {
                output += ""
            }
        } else {
            output += line
        }
    }

    return output.joinToString("\n")
}

private fun normalizeSingleTildeStrikethrough(markdown: String): String {
    if (!markdown.contains('~')) return markdown

    val output = StringBuilder(markdown.length)
    var inFence = false

    markdown.lineSequence().forEachIndexed { index, line ->
        if (index > 0) output.append('\n')

        val trimmed = line.trimStart()
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            output.append(line)
            inFence = !inFence
            return@forEachIndexed
        }

        output.append(
            if (inFence) {
                line
            } else {
                normalizeSingleTildeInLine(line)
            }
        )
    }

    return output.toString()
}

private val htmlParagraphOpenRegex = Regex("<p\\b[^>]*>", RegexOption.IGNORE_CASE)
private val htmlParagraphCloseRegex = Regex("</p\\s*>", RegexOption.IGNORE_CASE)
private val htmlBreakRegex = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)

private fun normalizeHtmlParagraphs(markdown: String): String {
    if (!markdown.contains('<')) return markdown

    val output = StringBuilder(markdown.length)
    var inFence = false

    markdown.lineSequence().forEachIndexed { index, line ->
        if (index > 0) output.append('\n')

        val trimmed = line.trimStart()
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            output.append(line)
            inFence = !inFence
            return@forEachIndexed
        }

        output.append(if (inFence) line else normalizeHtmlParagraphLine(line))
    }

    return output.toString()
}

private fun normalizeHtmlParagraphLine(line: String): String {
    if (!line.contains('<')) return line

    val parts = line.split('`')
    return buildString(line.length) {
        parts.forEachIndexed { index, part ->
            if (index > 0) append('`')
            append(
                if (index % 2 == 0) {
                    part
                        .replace(htmlParagraphOpenRegex, "\n")
                        .replace(htmlParagraphCloseRegex, "\n")
                        .replace(htmlBreakRegex, "  \n")
                } else {
                    part
                }
            )
        }
    }
}

private fun normalizeSingleTildeInLine(line: String): String {
    if (!line.contains('~')) return line

    val output = StringBuilder(line.length)
    var index = 0
    var inInlineCode = false

    while (index < line.length) {
        val current = line[index]
        if (current == '`') {
            output.append(current)
            inInlineCode = !inInlineCode
            index++
            continue
        }

        if (!inInlineCode && current == '~' && isSingleTildeDelimiter(line, index)) {
            val closeIndex = findSingleTildeClose(line, index + 1)
            if (closeIndex != -1) {
                output.append("~~")
                output.append(line.substring(index + 1, closeIndex))
                output.append("~~")
                index = closeIndex + 1
                continue
            }
        }

        output.append(current)
        index++
    }

    return output.toString()
}

private fun findSingleTildeClose(line: String, startIndex: Int): Int {
    var index = startIndex
    var inInlineCode = false

    while (index < line.length) {
        val current = line[index]
        if (current == '`') {
            inInlineCode = !inInlineCode
            index++
            continue
        }

        if (!inInlineCode && current == '~' && isSingleTildeDelimiter(line, index)) {
            val inner = line.substring(startIndex, index)
            if (inner.isNotBlank()) {
                return index
            }
        }

        index++
    }

    return -1
}

private fun isSingleTildeDelimiter(line: String, index: Int): Boolean {
    if (line.getOrNull(index - 1) == '~' || line.getOrNull(index + 1) == '~') return false
    if (index > 0 && line[index - 1] == '\\') return false
    return true
}

private fun normalizeLoosePipeTables(markdown: String): String {
    val lines = markdown.lines()
    if (lines.isEmpty()) return markdown

    val output = mutableListOf<String>()
    var i = 0
    var inFence = false

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            inFence = !inFence
            output += line
            i++
            continue
        }

        if (!inFence && isLoosePipeTableStart(lines, i)) {
            val block = mutableListOf<String>()
            while (i < lines.size && isLoosePipeTableLine(lines[i])) {
                block += lines[i]
                i++
            }
            output += normalizePipeTableBlock(block)
            continue
        }

        output += line
        i++
    }

    return output.joinToString("\n")
}

private fun isLoosePipeTableStart(lines: List<String>, index: Int): Boolean {
    val header = lines.getOrNull(index) ?: return false
    val separator = lines.getOrNull(index + 1) ?: return false
    return header.count { it == '|' } > 0 && isPipeTableSeparator(separator)
}

private fun isLoosePipeTableLine(line: String): Boolean {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.startsWith("***") || trimmed.startsWith("---")) return false
    return trimmed.contains('|') || isPipeTableSeparator(trimmed)
}

private fun isPipeTableSeparator(line: String): Boolean {
    val trimmed = line.trim().trim('|').trim()
    if (trimmed.isEmpty() || !trimmed.contains('-')) return false
    return trimmed.split('|').all { cell ->
        val value = cell.trim()
        value.length >= 3 && value.all { it == '-' || it == ':' }
    }
}

private fun normalizePipeTableBlock(block: List<String>): List<String> {
    if (block.size < 2) return block

    val parsedRows = block.map { line ->
        line.trim().trim('|').split('|').map { it.trim() }
    }
    val columnCount = parsedRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1

    return parsedRows.mapIndexed { index, cells ->
        val normalizedCells = cells.toMutableList()
        while (normalizedCells.size < columnCount) {
            normalizedCells += ""
        }

        if (index == 1 && isPipeTableSeparator(block[index])) {
            val separatorCells = normalizedCells.map { cell ->
                val trimmed = cell.trim()
                when {
                    trimmed.startsWith(":") && trimmed.endsWith(":") -> ":---:"
                    trimmed.endsWith(":") -> "---:"
                    trimmed.startsWith(":") -> ":---"
                    else -> "---"
                }
            }
            separatorCells.joinToString(prefix = "|", postfix = "|", separator = "|")
        } else {
            normalizedCells.joinToString(prefix = "|", postfix = "|", separator = "|")
        }
    }
}

private val InlineMarkdownLinkRegex = Regex("""\[[^]]+]\([^)]+\)""")

private fun splitLinkHeavyMarkdownBlocks(content: String): List<String> {
    if (!isLinkHeavyMarkdown(content)) return listOf(content)

    val blocks = mutableListOf<String>()
    val current = mutableListOf<String>()
    var inFence = false

    fun flush() {
        if (current.isNotEmpty()) {
            blocks += current.joinToString("\n").trim('\n')
            current.clear()
        }
    }

    content.lines().forEach { line ->
        val trimmed = line.trim()
        val startsFence = trimmed.startsWith("```")

        if (!inFence && trimmed.isBlank()) {
            flush()
            return@forEach
        }

        if (!inFence && trimmed.startsWith("#") && current.isNotEmpty()) {
            flush()
        }

        current += line

        if (startsFence) {
            inFence = !inFence
        }

        if (!inFence && trimmed.startsWith("#")) {
            flush()
        }
    }

    flush()
    return blocks.ifEmpty { listOf(content) }
}

private fun isLinkHeavyMarkdown(content: String): Boolean {
    var count = 0
    for (match in InlineMarkdownLinkRegex.findAll(content)) {
        count++
        if (count >= LINK_HEAVY_MARKDOWN_THRESHOLD) return true
    }
    return false
}

private const val LINK_HEAVY_MARKDOWN_THRESHOLD = 32

private sealed interface TaskRun {
    data class Markdown(val content: String) : TaskRun
    data class Task(val checked: Boolean, val content: String) : TaskRun
}

private fun splitTaskRuns(content: String): List<TaskRun> {
    val runs = mutableListOf<TaskRun>()
    val markdownBuffer = mutableListOf<String>()

    fun flushMarkdown() {
        if (markdownBuffer.isNotEmpty()) {
            runs += TaskRun.Markdown(markdownBuffer.joinToString("\n"))
            markdownBuffer.clear()
        }
    }

    content.lines().forEach { line ->
        val trimmedStart = line.trimStart()
        when {
            trimmedStart.startsWith("☑ ") -> {
                flushMarkdown()
                runs += TaskRun.Task(
                    checked = true,
                    content = trimmedStart.removePrefix("☑ ").trim()
                )
            }
            trimmedStart.startsWith("☐ ") -> {
                flushMarkdown()
                runs += TaskRun.Task(
                    checked = false,
                    content = trimmedStart.removePrefix("☐ ").trim()
                )
            }
            else -> markdownBuffer += line
        }
    }
    flushMarkdown()
    return runs
}
