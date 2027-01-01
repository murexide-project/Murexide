package com.juhao.murexide.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.LruCache
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object CodeBlockRenderCache {
    private const val LINES_CACHE_SIZE = 192
    private const val CHUNK_CACHE_SIZE = 256

    private data class ChunkCacheKey(
        val plainCode: String,
        val language: String,
        val isDarkTheme: Boolean,
        val highlightEnabled: Boolean,
        val lineOffset: Int,
        val hasNotations: Boolean
    )

    private val parsedLinesCache = object : LruCache<String, List<MarkdownCodeLine>>(LINES_CACHE_SIZE) {}
    private val annotatedChunkCache = object : LruCache<ChunkCacheKey, List<AnnotatedString>>(CHUNK_CACHE_SIZE) {}

    fun getOrParseLines(code: String): List<MarkdownCodeLine> {
        synchronized(parsedLinesCache) {
            parsedLinesCache.get(code)?.let { return it }
        }
        val parsed = markdownCodeLines(code)
        synchronized(parsedLinesCache) {
            parsedLinesCache.put(code, parsed)
        }
        return parsed
    }

    fun getCachedChunks(
        plainCode: String,
        language: String,
        isDarkTheme: Boolean,
        highlightEnabled: Boolean,
        lineOffset: Int,
        hasNotations: Boolean
    ): List<AnnotatedString>? {
        val key = ChunkCacheKey(
            plainCode = plainCode,
            language = language,
            isDarkTheme = isDarkTheme,
            highlightEnabled = highlightEnabled,
            lineOffset = lineOffset,
            hasNotations = hasNotations
        )
        return synchronized(annotatedChunkCache) {
            annotatedChunkCache.get(key)
        }
    }

    fun putCachedChunks(
        plainCode: String,
        language: String,
        isDarkTheme: Boolean,
        highlightEnabled: Boolean,
        lineOffset: Int,
        hasNotations: Boolean,
        chunks: List<AnnotatedString>
    ) {
        val key = ChunkCacheKey(
            plainCode = plainCode,
            language = language,
            isDarkTheme = isDarkTheme,
            highlightEnabled = highlightEnabled,
            lineOffset = lineOffset,
            hasNotations = hasNotations
        )
        synchronized(annotatedChunkCache) {
            annotatedChunkCache.put(key, chunks)
        }
    }
}

internal const val CODE_INLINE_CHUNK_LINES = 80
private const val SYNC_HIGHLIGHT_CHAR_THRESHOLD = 1_200

internal fun buildCodeAnnotatedChunks(
    plainVisibleCode: String,
    visibleLines: List<MarkdownCodeLine>,
    allLinesHasFocus: Boolean,
    codeOptions: MarkdownCodeOptions,
    highlightEnabled: Boolean,
    isDarkTheme: Boolean,
    detectedLang: String,
    lineHighlightColor: Color,
    errorColor: Color,
    warningBgColor: Color,
    addedBgColor: Color,
    textColor: Color,
    chunkSize: Int = CODE_INLINE_CHUNK_LINES
): List<AnnotatedString> {
    if (visibleLines.isEmpty()) return emptyList()
    val palette = SyntaxPalette.forTheme(isDarkTheme)
    val syntaxSpans = if (highlightEnabled && plainVisibleCode.isNotEmpty()) {
        CodeSyntaxHighlighter.getSpans(plainVisibleCode, detectedLang)
    } else {
        emptyList()
    }

    // Build line start offsets within plainVisibleCode for O(1) chunk slicing
    val lineStarts = IntArray(visibleLines.size)
    var running = 0
    for (i in visibleLines.indices) {
        lineStarts[i] = running
        running += visibleLines[i].text.length + 1
    }

    val chunks = ArrayList<AnnotatedString>((visibleLines.size + chunkSize - 1) / chunkSize)
    var spanIdx = 0
    var chunkLineStart = 0
    while (chunkLineStart < visibleLines.size) {
        val chunkLineEnd = minOf(chunkLineStart + chunkSize, visibleLines.size)
        val charStart = lineStarts[chunkLineStart]
        val lastLineIdx = chunkLineEnd - 1
        val charEnd = (lineStarts[lastLineIdx] + visibleLines[lastLineIdx].text.length)
            .coerceIn(charStart, plainVisibleCode.length)
        val chunkPlain = plainVisibleCode.substring(charStart, charEnd)

        while (spanIdx < syntaxSpans.size && syntaxSpans[spanIdx].end <= charStart) {
            spanIdx++
        }

        val annotated = buildAnnotatedString {
            append(chunkPlain)
            var sIdx = spanIdx
            while (sIdx < syntaxSpans.size) {
                val span = syntaxSpans[sIdx]
                if (span.start >= charEnd) break
                val localStart = (span.start - charStart).coerceIn(0, chunkPlain.length)
                val localEnd = (span.end - charStart).coerceIn(localStart, chunkPlain.length)
                if (localEnd > localStart) {
                    addStyle(palette.styleFor(span.kind), localStart, localEnd)
                }
                sIdx++
            }

            for (lineIndex in chunkLineStart until chunkLineEnd) {
                val line = visibleLines[lineIndex]
                val localStart = (lineStarts[lineIndex] - charStart).coerceIn(0, chunkPlain.length)
                val localEnd = (localStart + line.text.length).coerceIn(localStart, chunkPlain.length)
                val background = when {
                    "error" in line.notation || "--" in line.notation -> errorColor
                    "warning" in line.notation -> warningBgColor
                    "++" in line.notation -> addedBgColor
                    "highlight" in line.notation || codeOptions.highlights(lineIndex + 1) -> lineHighlightColor
                    else -> Color.Unspecified
                }
                val dimmed = allLinesHasFocus && "focus" !in line.notation
                if (localEnd > localStart && (background != Color.Unspecified || dimmed)) {
                    addStyle(
                        SpanStyle(
                            background = background,
                            color = if (dimmed) textColor.copy(alpha = 0.4f) else Color.Unspecified
                        ),
                        localStart,
                        localEnd
                    )
                }
            }
        }
        chunks.add(annotated)
        chunkLineStart = chunkLineEnd
    }
    return chunks
}

@Composable
internal fun rememberAsyncHighlightedCodeChunks(
    plainVisibleCode: String,
    visibleLines: List<MarkdownCodeLine>,
    allLinesHasFocus: Boolean,
    codeOptions: MarkdownCodeOptions,
    highlightEnabled: Boolean,
    isDarkTheme: Boolean,
    detectedLang: String,
    lineHighlightColor: Color,
    errorColor: Color,
    warningBgColor: Color,
    addedBgColor: Color,
    textColor: Color
): State<List<AnnotatedString>> {
    val hasNotations = remember(visibleLines, codeOptions, allLinesHasFocus) {
        allLinesHasFocus ||
            codeOptions.highlightedLines.isNotEmpty() ||
            visibleLines.any { it.notation.isNotEmpty() }
    }

    val cached = remember(
        plainVisibleCode,
        detectedLang,
        isDarkTheme,
        highlightEnabled,
        hasNotations
    ) {
        CodeBlockRenderCache.getCachedChunks(
            plainCode = plainVisibleCode,
            language = detectedLang,
            isDarkTheme = isDarkTheme,
            highlightEnabled = highlightEnabled,
            lineOffset = 0,
            hasNotations = hasNotations
        ) ?: if (plainVisibleCode.length <= SYNC_HIGHLIGHT_CHAR_THRESHOLD || !highlightEnabled) {
            buildCodeAnnotatedChunks(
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
            ).also { built ->
                CodeBlockRenderCache.putCachedChunks(
                    plainCode = plainVisibleCode,
                    language = detectedLang,
                    isDarkTheme = isDarkTheme,
                    highlightEnabled = highlightEnabled,
                    lineOffset = 0,
                    hasNotations = hasNotations,
                    chunks = built
                )
            }
        } else {
            null
        }
    }

    val plainFallback = remember(visibleLines, cached) {
        cached ?: visibleLines.chunked(CODE_INLINE_CHUNK_LINES).map { slice ->
            AnnotatedString(slice.joinToString("\n") { it.text })
        }
    }

    return produceState(
        initialValue = plainFallback,
        plainVisibleCode,
        detectedLang,
        isDarkTheme,
        highlightEnabled,
        hasNotations,
        cached
    ) {
        if (cached != null) {
            value = cached
            return@produceState
        }
        val computed = withContext(Dispatchers.Default) {
            buildCodeAnnotatedChunks(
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
        }
        CodeBlockRenderCache.putCachedChunks(
            plainCode = plainVisibleCode,
            language = detectedLang,
            isDarkTheme = isDarkTheme,
            highlightEnabled = highlightEnabled,
            lineOffset = 0,
            hasNotations = hasNotations,
            chunks = computed
        )
        value = computed
    }
}

@Composable
internal fun CodeBlockFullScreenDialog(
    code: String,
    codeLines: List<MarkdownCodeLine>,
    codeOptions: MarkdownCodeOptions,
    languageLabel: String,
    detectedLang: String,
    highlightEnabled: Boolean,
    showLineNumbersInitial: Boolean,
    showDownloadButton: Boolean,
    isDarkTheme: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val horizontalScrollState = rememberScrollState()
    val listState = rememberLazyListState()

    var softWrap by remember { mutableStateOf(false) }
    var fontSizeSp by remember { mutableFloatStateOf(13.5f) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchOrd by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    var downloaded by remember { mutableStateOf(false) }
    var savingDownload by remember { mutableStateOf(false) }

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

    val plainAllCode = remember(codeLines) {
        codeLines.joinToString("\n") { it.text }
    }
    val allLinesHasFocus = remember(codeLines) {
        codeLines.any { "focus" in it.notation }
    }

    val lineHighlightColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
    val errorColor = MaterialTheme.colorScheme.errorContainer
    val warningBgColor = if (isDarkTheme) Color(0x44FFB74D) else Color(0xFFFFE0A0)
    val addedBgColor = if (isDarkTheme) Color(0x3866BB6A) else Color(0xFFB9E8C4)
    val textColor = MaterialTheme.colorScheme.onSurface
    val searchMatchBg = MaterialTheme.colorScheme.tertiaryContainer
    val searchMatchFg = MaterialTheme.colorScheme.onTertiaryContainer
    val activeMatchBg = MaterialTheme.colorScheme.primary
    val activeMatchFg = MaterialTheme.colorScheme.onPrimary

    // Build per-line AnnotatedStrings asynchronously for virtualized LazyColumn scrolling
    val highlightedLines by produceState<List<AnnotatedString>>(
        initialValue = remember(codeLines) { codeLines.map { AnnotatedString(it.text) } },
        plainAllCode,
        detectedLang,
        highlightEnabled,
        isDarkTheme
    ) {
        value = withContext(Dispatchers.Default) {
            buildCodeAnnotatedChunks(
                plainVisibleCode = plainAllCode,
                visibleLines = codeLines,
                allLinesHasFocus = allLinesHasFocus,
                codeOptions = codeOptions,
                highlightEnabled = highlightEnabled,
                isDarkTheme = isDarkTheme,
                detectedLang = detectedLang,
                lineHighlightColor = lineHighlightColor,
                errorColor = errorColor,
                warningBgColor = warningBgColor,
                addedBgColor = addedBgColor,
                textColor = textColor,
                chunkSize = 1
            )
        }
    }

    val matchedLineIndices by remember(codeLines, searchQuery) {
        derivedStateOf {
            val q = searchQuery.trim()
            if (q.isEmpty()) {
                emptyList()
            } else {
                codeLines.mapIndexedNotNull { index, line ->
                    if (line.text.contains(q, ignoreCase = true)) index else null
                }
            }
        }
    }

    LaunchedEffect(matchedLineIndices) {
        activeMatchOrd = 0
        matchedLineIndices.firstOrNull()?.let { targetIdx ->
            listState.animateScrollToItem((targetIdx - 2).coerceAtLeast(0))
        }
    }

    val activeMatchedLineIndex = matchedLineIndices.getOrNull(activeMatchOrd)
    val lineCount = codeLines.size
    val lineNumberDigits = remember(lineCount) { lineCount.coerceAtLeast(1).toString().length }
    val gutterMinWidth = remember(lineNumberDigits, fontSizeSp) {
        ((lineNumberDigits * (fontSizeSp * 0.65f)) + 20f).dp
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("code_block_fullscreen_dialog"),
            color = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Header toolbar
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 2.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("code_fullscreen_close_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.FullscreenExit,
                                    contentDescription = "退出全屏预览"
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = languageLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$lineCount 行 · ${code.length} 字符",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }

                            IconButton(
                                onClick = {
                                    showSearch = !showSearch
                                    if (!showSearch) searchQuery = ""
                                },
                                modifier = Modifier.testTag("code_fullscreen_search_toggle")
                            ) {
                                Icon(
                                    imageVector = AppIcons.Search,
                                    contentDescription = "搜索代码",
                                    tint = if (showSearch) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { softWrap = !softWrap },
                                modifier = Modifier.testTag("code_fullscreen_wrap_toggle")
                            ) {
                                Text(
                                    text = if (softWrap) "不换行" else "换行",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (softWrap) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }

                            IconButton(
                                onClick = { fontSizeSp = (fontSizeSp - 1.5f).coerceAtLeast(10.5f) },
                                enabled = fontSizeSp > 10.5f,
                                modifier = Modifier.testTag("code_fullscreen_zoom_out")
                            ) {
                                Text(
                                    text = "A-",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            IconButton(
                                onClick = { fontSizeSp = (fontSizeSp + 1.5f).coerceAtMost(22.5f) },
                                enabled = fontSizeSp < 22.5f,
                                modifier = Modifier.testTag("code_fullscreen_zoom_in")
                            ) {
                                Text(
                                    text = "A+",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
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
                                    },
                                    modifier = Modifier.testTag("code_fullscreen_download_button")
                                ) {
                                    Icon(
                                        imageVector = if (downloaded) AppIcons.Check else AppIcons.Download,
                                        contentDescription = "下载代码文件",
                                        tint = if (downloaded) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
                                    copied = true
                                    Toast.makeText(context, "代码已复制到剪贴板", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.testTag("code_fullscreen_copy_button")
                            ) {
                                Icon(
                                    imageVector = if (copied) AppIcons.Check else AppIcons.ContentCopy,
                                    contentDescription = "复制全部代码",
                                    tint = if (copied) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        // Collapsible in-code search bar
                        AnimatedVisibility(
                            visible = showSearch,
                            enter = expandVertically(tween(160)) + fadeIn(tween(160)),
                            exit = shrinkVertically(tween(140)) + fadeOut(tween(140))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 6.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 38.dp)
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Box(modifier = Modifier.weight(1f)) {
                                            if (searchQuery.isEmpty()) {
                                                Text(
                                                    text = "在代码中查找关键字…",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                )
                                            }
                                            BasicTextField(
                                                value = searchQuery,
                                                onValueChange = { searchQuery = it },
                                                singleLine = true,
                                                textStyle = TextStyle(
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontSize = 13.sp,
                                                    fontFamily = FontFamily.Monospace
                                                ),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("code_fullscreen_search_input")
                                            )
                                        }
                                        if (searchQuery.isNotEmpty()) {
                                            Text(
                                                text = if (matchedLineIndices.isEmpty()) {
                                                    "0/0"
                                                } else {
                                                    "${activeMatchOrd + 1}/${matchedLineIndices.size}"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (matchedLineIndices.isEmpty()) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                }

                                IconButton(
                                    enabled = matchedLineIndices.size > 1,
                                    onClick = {
                                        if (matchedLineIndices.isNotEmpty()) {
                                            val prev = (activeMatchOrd - 1 + matchedLineIndices.size) % matchedLineIndices.size
                                            activeMatchOrd = prev
                                            scope.launch {
                                                listState.animateScrollToItem((matchedLineIndices[prev] - 2).coerceAtLeast(0))
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = AppIcons.KeyboardArrowUp,
                                        contentDescription = "上一处匹配",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                IconButton(
                                    enabled = matchedLineIndices.size > 1,
                                    onClick = {
                                        if (matchedLineIndices.isNotEmpty()) {
                                            val next = (activeMatchOrd + 1) % matchedLineIndices.size
                                            activeMatchOrd = next
                                            scope.launch {
                                                listState.animateScrollToItem((matchedLineIndices[next] - 2).coerceAtLeast(0))
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = AppIcons.KeyboardArrowDown,
                                        contentDescription = "下一处匹配",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                val codeTextStyle = remember(fontSizeSp) {
                    TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.56f).sp,
                        letterSpacing = 0.sp
                    )
                }
                val gutterDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                val trimmedQuery = searchQuery.trim()

                SelectionContainer(modifier = Modifier.weight(1f)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("code_fullscreen_lazy_list"),
                        contentPadding = PaddingValues(vertical = 10.dp)
                    ) {
                        itemsIndexed(
                            items = highlightedLines,
                            key = { idx, _ -> idx }
                        ) { index, lineAnnotated ->
                            val isActiveMatchLine = activeMatchedLineIndex == index
                            val displayLine = remember(
                                lineAnnotated,
                                trimmedQuery,
                                isActiveMatchLine,
                                searchMatchBg,
                                searchMatchFg,
                                activeMatchBg,
                                activeMatchFg
                            ) {
                                if (trimmedQuery.isEmpty() || !lineAnnotated.text.contains(trimmedQuery, ignoreCase = true)) {
                                    lineAnnotated
                                } else {
                                    buildAnnotatedString {
                                        append(lineAnnotated)
                                        var from = 0
                                        while (from < lineAnnotated.text.length) {
                                            val hit = lineAnnotated.text.indexOf(trimmedQuery, from, ignoreCase = true)
                                            if (hit < 0) break
                                            val end = (hit + trimmedQuery.length).coerceAtMost(lineAnnotated.text.length)
                                            addStyle(
                                                SpanStyle(
                                                    background = if (isActiveMatchLine) activeMatchBg else searchMatchBg,
                                                    color = if (isActiveMatchLine) activeMatchFg else searchMatchFg,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                hit,
                                                end
                                            )
                                            from = end
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isActiveMatchLine) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                        } else {
                                            Color.Transparent
                                        }
                                    ),
                                verticalAlignment = Alignment.Top
                            ) {
                                if (showLineNumbersInitial) {
                                    Text(
                                        text = (index + 1).toString(),
                                        style = codeTextStyle,
                                        color = if (isActiveMatchLine) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                        },
                                        textAlign = TextAlign.End,
                                        softWrap = false,
                                        modifier = Modifier
                                            .widthIn(min = gutterMinWidth)
                                            .fillMaxHeight()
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
                                            .padding(horizontal = 8.dp)
                                    )
                                }

                                val lineModifier = if (softWrap) {
                                    Modifier
                                        .weight(1f)
                                        .padding(horizontal = 12.dp)
                                } else {
                                    Modifier
                                        .weight(1f)
                                        .horizontalScroll(horizontalScrollState)
                                        .padding(horizontal = 12.dp)
                                }

                                Text(
                                    text = if (displayLine.isEmpty()) AnnotatedString(" ") else displayLine,
                                    style = codeTextStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    softWrap = softWrap,
                                    modifier = lineModifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
