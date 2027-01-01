package com.juhao.murexide.ui.chat.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.juhao.murexide.data.MentionToken
import com.juhao.murexide.datastore.LoadingIndicatorStyle
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.LiteHtmlContent
import com.juhao.murexide.ui.components.MarkdownText
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import kotlinx.coroutines.delay

private data class EditorSnapshot(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
    val mentions: List<MentionToken>
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FullScreenComposerOverlay(
    inputText: String,
    inputSelectionStart: Int,
    inputSelectionEnd: Int,
    mentions: List<MentionToken>,
    sendType: String,
    isSending: Boolean,
    chatType: Int,
    limitedMsgType: List<Int>,
    contextBannerTitle: String?,
    contextBannerSubtitle: String?,
    placeholder: String,
    onSendTypeChange: (String) -> Unit,
    onTextChange: (String, List<MentionToken>, Int, Int) -> Unit,
    onMentionTriggered: (Int) -> Unit,
    onSendClick: () -> Unit,
    onCancelSend: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onDismiss() }

    val focusRequester = remember { FocusRequester() }
    var isPreviewMode by remember { mutableStateOf(false) }
    var isToolbarCollapsed by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val undoStack = remember { mutableStateListOf<EditorSnapshot>() }
    val redoStack = remember { mutableStateListOf<EditorSnapshot>() }

    val localFieldValue = remember {
        mutableStateOf(
            TextFieldValue(
                text = inputText,
                selection = TextRange(
                    start = inputSelectionStart.coerceIn(0, inputText.length),
                    end = inputSelectionEnd.coerceIn(0, inputText.length)
                )
            )
        )
    }
    var lastEmittedText by remember { mutableStateOf(inputText) }
    var lastEmittedMentions by remember { mutableStateOf(mentions) }

    LaunchedEffect(inputText, inputSelectionStart, inputSelectionEnd, mentions) {
        if (inputText != lastEmittedText || mentions != lastEmittedMentions) {
            localFieldValue.value = TextFieldValue(
                text = inputText,
                selection = TextRange(
                    start = inputSelectionStart.coerceIn(0, inputText.length),
                    end = inputSelectionEnd.coerceIn(0, inputText.length)
                )
            )
            lastEmittedText = inputText
            lastEmittedMentions = mentions
        } else if (localFieldValue.value.composition == null) {
            val targetSelection = TextRange(
                start = inputSelectionStart.coerceIn(0, inputText.length),
                end = inputSelectionEnd.coerceIn(0, inputText.length)
            )
            if (localFieldValue.value.selection != targetSelection) {
                localFieldValue.value = localFieldValue.value.copy(selection = targetSelection)
            }
        }
    }

    LaunchedEffect(sendType) {
        if (sendType == "text" && isPreviewMode) {
            isPreviewMode = false
        }
    }

    LaunchedEffect(isPreviewMode) {
        if (!isPreviewMode) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(2800L)
            statusBanner = null
        }
    }

    fun pushUndoSnapshot() {
        val current = EditorSnapshot(
            text = localFieldValue.value.text,
            selectionStart = localFieldValue.value.selection.start,
            selectionEnd = localFieldValue.value.selection.end,
            mentions = mentions
        )
        if (undoStack.lastOrNull() != current) {
            undoStack.add(current)
            if (undoStack.size > 60) {
                undoStack.removeAt(0)
            }
        }
        redoStack.clear()
    }

    fun commitTextUpdate(
        newText: String,
        newMentions: List<MentionToken>,
        newStart: Int,
        newEnd: Int,
        recordUndo: Boolean = true
    ) {
        if (recordUndo && newText != localFieldValue.value.text) {
            pushUndoSnapshot()
        }
        val clampedStart = newStart.coerceIn(0, newText.length)
        val clampedEnd = newEnd.coerceIn(0, newText.length)
        localFieldValue.value = TextFieldValue(
            text = newText,
            selection = TextRange(clampedStart, clampedEnd)
        )
        lastEmittedText = newText
        lastEmittedMentions = newMentions
        onTextChange(newText, newMentions, clampedStart, clampedEnd)
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        val current = EditorSnapshot(
            text = localFieldValue.value.text,
            selectionStart = localFieldValue.value.selection.start,
            selectionEnd = localFieldValue.value.selection.end,
            mentions = mentions
        )
        val previous = undoStack.removeAt(undoStack.lastIndex)
        redoStack.add(current)
        commitTextUpdate(
            newText = previous.text,
            newMentions = previous.mentions,
            newStart = previous.selectionStart,
            newEnd = previous.selectionEnd,
            recordUndo = false
        )
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        val current = EditorSnapshot(
            text = localFieldValue.value.text,
            selectionStart = localFieldValue.value.selection.start,
            selectionEnd = localFieldValue.value.selection.end,
            mentions = mentions
        )
        val next = redoStack.removeAt(redoStack.lastIndex)
        undoStack.add(current)
        commitTextUpdate(
            newText = next.text,
            newMentions = next.mentions,
            newStart = next.selectionStart,
            newEnd = next.selectionEnd,
            recordUndo = false
        )
    }

    val lineCount = remember(inputText) {
        if (inputText.isEmpty()) 0 else inputText.count { it == '\n' } + 1
    }
    val canPreview = sendType != "text"

    val autocompleteSuggestions = remember(localFieldValue.value, sendType, isPreviewMode) {
        if (isPreviewMode) {
            emptyList()
        } else {
            val field = localFieldValue.value
            CodeAutocompleteEngine.computeSuggestions(
                text = field.text,
                selectionStart = field.selection.start,
                selectionEnd = field.selection.end,
                sendType = sendType
            )
        }
    }

    val launchOfficialVoiceToText = rememberOfficialVoiceToTextLauncher(
        onInsertText = { dictated ->
            val current = localFieldValue.value
            val replaced = com.juhao.murexide.utils.MentionUtils.replaceRange(
                text = current.text,
                mentions = mentions,
                selection = current.selection,
                replacement = dictated
            )
            commitTextUpdate(
                newText = replaced.text,
                newMentions = replaced.mentions,
                newStart = replaced.selection.start,
                newEnd = replaced.selection.end
            )
        }
    )

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("fullscreen_composer_overlay"),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("fullscreen_composer_exit_button")
                ) {
                    Icon(
                        imageVector = AppIcons.FullscreenExit,
                        contentDescription = "退出全屏编辑"
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = contextBannerTitle?.takeIf { it.isNotBlank() } ?: "全屏编辑",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (inputText.isEmpty()) {
                            "${composerFormatMeta(sendType).menuLabel}模式"
                        } else {
                            "${inputText.length} 字 · $lineCount 行"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (canPreview) {
                    IconButton(
                        onClick = { isPreviewMode = !isPreviewMode },
                        modifier = Modifier.testTag("fullscreen_composer_preview_toggle")
                    ) {
                        Icon(
                            imageVector = if (isPreviewMode) AppIcons.Edit else AppIcons.Visibility,
                            contentDescription = if (isPreviewMode) "返回编辑" else "实时预览",
                            tint = if (isPreviewMode) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                FilledTonalButton(
                    onClick = {
                        if (isSending) {
                            onCancelSend()
                        } else if (inputText.isNotBlank()) {
                            onSendClick()
                            onDismiss()
                        }
                    },
                    enabled = isSending || inputText.isNotBlank(),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("fullscreen_composer_send_button")
                ) {
                    if (isSending) {
                        AppLoadingIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            style = LoadingIndicatorStyle.CIRCULAR
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("取消")
                    } else {
                        AutoMirroredIcon(
                            imageVector = AppIcons.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("发送")
                    }
                }
            }

            // Optional reply/edit/command context bar
            if (!contextBannerSubtitle.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text(
                        text = contextBannerSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Format mode selector chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ComposerFormatMetas.forEach { meta ->
                    val allowed = meta.contentType == null || meta.contentType !in limitedMsgType
                    val selected = sendType == meta.type
                    FilterChip(
                        selected = selected,
                        enabled = allowed,
                        onClick = { onSendTypeChange(meta.type) },
                        label = { Text(meta.label, maxLines = 1) },
                        leadingIcon = {
                            FormatOptionIcon(
                                type = meta.type,
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else if (allowed) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("fullscreen_format_chip_${meta.type}")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // Inline feedback banner (e.g. JSON validation / prettify result)
            AnimatedVisibility(
                visible = statusBanner != null,
                enter = fadeIn(tween(150)) + expandVertically(tween(150)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(150))
            ) {
                statusBanner?.let { (message, isError) ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(12.dp),
                        color = if (isError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isError) AppIcons.ErrorOutline else AppIcons.CheckCircle,
                                contentDescription = null,
                                tint = if (isError) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isError) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Main editing / preview area with floating capsule format toolbar & autocomplete overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                AnimatedContent(
                    targetState = isPreviewMode,
                    transitionSpec = {
                        fadeIn(tween(160)) togetherWith fadeOut(tween(160))
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "fullscreen_editor_preview_mode"
                ) { previewing ->
                    if (previewing) {
                        FullScreenFormatPreview(
                            sendType = sendType,
                            content = inputText,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val editorScrollState = rememberScrollState()
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(editorScrollState)
                                .padding(
                                    start = 18.dp,
                                    end = 18.dp,
                                    top = 14.dp,
                                    bottom = 120.dp
                                )
                        ) {
                            MessageTextField(
                                value = localFieldValue.value,
                                mentions = mentions,
                                enabled = true,
                                textColor = MaterialTheme.colorScheme.onSurface,
                                hintColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                textSizeSp = if (sendType == "html" || sendType == "a2ui") 14.5f else 16f,
                                focusRequester = focusRequester,
                                hintText = placeholder.ifBlank { placeholderForSendType(sendType) },
                                sendType = sendType,
                                onValueChange = { new, updatedMentions, insertedText, insertPosition ->
                                    if (new.text != localFieldValue.value.text && new.composition == null) {
                                        pushUndoSnapshot()
                                    }
                                    localFieldValue.value = new
                                    lastEmittedText = new.text
                                    lastEmittedMentions = updatedMentions
                                    onTextChange(
                                        new.text,
                                        updatedMentions,
                                        new.selection.start,
                                        new.selection.end
                                    )
                                    if (insertedText == "@") {
                                        onMentionTriggered(insertPosition)
                                    }
                                },
                                onFocused = {},
                                sendOnEnter = false,
                                onSendKey = {},
                                minLines = 12,
                                maxLines = Int.MAX_VALUE,
                                useMonospaceFont = sendType == "html" || sendType == "a2ui",
                                contentAlignment = Alignment.TopStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 260.dp)
                                    .testTag("fullscreen_composer_text_field")
                            )
                        }
                    }
                }

                // Floating autocomplete & format toolbar overlay above IME
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isPreviewMode,
                    enter = fadeIn(tween(150)) + expandVertically(tween(150)),
                    exit = fadeOut(tween(150)) + shrinkVertically(tween(150)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CodeAutocompleteFloatingBar(
                            suggestions = autocompleteSuggestions,
                            onSelectCandidate = { candidate ->
                                val current = localFieldValue.value
                                val replaced = com.juhao.murexide.utils.MentionUtils.replaceRange(
                                    text = current.text,
                                    mentions = mentions,
                                    selection = TextRange(candidate.replaceStart, candidate.replaceEnd),
                                    replacement = candidate.insertText
                                )
                                val nextCursor = (candidate.replaceStart.coerceIn(0, current.text.length) +
                                    candidate.cursorOffsetInInsert).coerceIn(0, replaced.text.length)
                                commitTextUpdate(
                                    newText = replaced.text,
                                    newMentions = replaced.mentions,
                                    newStart = nextCursor,
                                    newEnd = nextCursor
                                )
                            }
                        )

                        AnimatedContent(
                            targetState = isToolbarCollapsed,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(150))
                            },
                            label = "floating_format_toolbar_collapse"
                        ) { collapsed ->
                            if (collapsed) {
                                Surface(
                                    onClick = { isToolbarCollapsed = false },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                                    tonalElevation = 4.dp,
                                    shadowElevation = 8.dp,
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("fullscreen_floating_toolbar_expand")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .heightIn(min = 44.dp)
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Tune,
                                            contentDescription = "展开悬浮格式工具栏",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "格式工具",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(26.dp),
                                    tonalElevation = 4.dp,
                                    shadowElevation = 10.dp,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("fullscreen_floating_toolbar")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { performUndo() },
                                            enabled = undoStack.isNotEmpty(),
                                            modifier = Modifier.testTag("fullscreen_toolbar_undo")
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Undo,
                                                contentDescription = "撤销",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { performRedo() },
                                            enabled = redoStack.isNotEmpty(),
                                            modifier = Modifier.testTag("fullscreen_toolbar_redo")
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Redo,
                                                contentDescription = "重做",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = launchOfficialVoiceToText,
                                            modifier = Modifier.testTag("fullscreen_toolbar_voice_to_text")
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.GraphicEq,
                                                contentDescription = "语音转文字",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = 2.dp)
                                                .width(1.dp)
                                                .height(22.dp)
                                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        )

                                        AnimatedContent(
                                            targetState = sendType,
                                            transitionSpec = {
                                                fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                                            },
                                            modifier = Modifier.weight(1f),
                                            label = "format_toolbar_tools"
                                        ) { activeType ->
                                            val activeTools = remember(activeType, chatType) {
                                                formatToolsForType(activeType, canMention = chatType == 2)
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState())
                                                    .padding(horizontal = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                activeTools.forEach { tool ->
                                                    FormatToolChip(
                                                        tool = tool,
                                                        onClick = {
                                                            val currentVal = localFieldValue.value
                                                            val result = applyComposerFormatTool(
                                                                text = currentVal.text,
                                                                selectionStart = currentVal.selection.start,
                                                                selectionEnd = currentVal.selection.end,
                                                                tool = tool
                                                            )
                                                            if (result.text != currentVal.text ||
                                                                result.selectionStart != currentVal.selection.start ||
                                                                result.selectionEnd != currentVal.selection.end
                                                            ) {
                                                                val preserveMentions = if (result.text == currentVal.text) {
                                                                    mentions
                                                                } else {
                                                                    emptyList()
                                                                }
                                                                commitTextUpdate(
                                                                    newText = result.text,
                                                                    newMentions = preserveMentions,
                                                                    newStart = result.selectionStart,
                                                                    newEnd = result.selectionEnd
                                                                )
                                                                if (tool.kind == FormatToolKind.ACTION_MENTION) {
                                                                    onMentionTriggered(result.selectionStart - 1)
                                                                }
                                                            }
                                                            result.feedbackMessage?.let { msg ->
                                                                statusBanner = msg to result.isError
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        if (inputText.isNotEmpty()) {
                                            IconButton(
                                                onClick = {
                                                    commitTextUpdate(
                                                        newText = "",
                                                        newMentions = emptyList(),
                                                        newStart = 0,
                                                        newEnd = 0
                                                    )
                                                },
                                                modifier = Modifier.testTag("fullscreen_toolbar_clear")
                                            ) {
                                                Icon(
                                                    imageVector = AppIcons.Delete,
                                                    contentDescription = "清空内容",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { isToolbarCollapsed = true },
                                            modifier = Modifier.testTag("fullscreen_floating_toolbar_collapse")
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.KeyboardArrowDown,
                                                contentDescription = "收起悬浮工具栏",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatToolChip(
    tool: ComposerFormatTool,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("format_tool_${tool.id}")
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (!tool.badge.isNullOrBlank()) {
                Text(
                    text = tool.badge,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
            if (tool.badge != tool.label) {
                Text(
                    text = tool.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FullScreenFormatPreview(
    sendType: String,
    content: String,
    modifier: Modifier = Modifier
) {
    if (content.isBlank()) {
        Box(
            modifier = modifier.padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "暂无可预览内容",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                when (sendType) {
                    "markdown" -> MarkdownText(
                        markdown = content,
                        enableTextSelection = true
                    )

                    "html" -> LiteHtmlContent(
                        htmlContent = content,
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )

                    "a2ui" -> A2uiContent(
                        content = content,
                        hideImages = false,
                        isSelectionMode = false,
                        onSelectionClick = {},
                        onButtonClick = {},
                        modifier = Modifier.fillMaxWidth()
                    )

                    else -> Text(
                        text = content,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}
