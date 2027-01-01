package com.juhao.murexide.ui.chat.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.juhao.murexide.data.MentionToken
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.datastore.LoadingIndicatorStyle
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.datastore.UserAccount
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.Avatar
import kotlin.math.abs
import kotlin.math.roundToInt

private val SendButtonVisualSize = 38.dp
private val SendFormatOptionWidth = 48.dp
private val SendFormatPickerHeight = 48.dp
private val SendFormatPickerGap = 8.dp

private data class SendFormatOption(
    val type: String?,
    val label: String
)

private val SendFormatOptions = listOf(
    SendFormatOption(type = null, label = "取消"),
    SendFormatOption(type = "text", label = "普通文本"),
    SendFormatOption(type = "markdown", label = "Markdown"),
    SendFormatOption(type = "html", label = "HTML"),
    SendFormatOption(type = "a2ui", label = "A2UI")
)

internal fun sendFormatOptionIndex(
    horizontalDrag: Float,
    initialIndex: Int,
    optionWidth: Float,
    optionCount: Int
): Int {
    require(optionWidth > 0f)
    require(optionCount > 0)
    require(initialIndex in 0 until optionCount)

    return (initialIndex + (horizontalDrag / optionWidth).roundToInt())
        .coerceIn(0, optionCount - 1)
}

@Composable
fun MessageInput(
    inputText: String,
    inputSelectionStart: Int,
    inputSelectionEnd: Int,
    sendType: String = "text",
    onSendTypeChange: (String) -> Unit = {},
    isSending: Boolean = false,
    onTextChange: (String, List<MentionToken>, Int, Int) -> Unit,
    onSendClick: () -> Unit,
    onCancelSend: () -> Unit,
    onSendWithType: (String) -> Unit,
    onAddAlbumClick: () -> Unit,
    onAddFileClick: () -> Unit,
    isEmojiPanelVisible: Boolean = false,
    onEmojiClick: () -> Unit,
    isInstructionPanelVisible: Boolean = false,
    onInstructionClick: () -> Unit = {},
    onVoiceClick: () -> Unit = {},
    onOpenFullScreen: () -> Unit = {},
    mentions: List<MentionToken> = emptyList(),
    onMentionTriggered: (Int) -> Unit = {},
    focusRequester: FocusRequester,
    onInputFocused: () -> Unit = {},
    limitedMsgType: List<Int> = emptyList(),
    accounts: List<UserAccount> = emptyList(),
    activeAccountId: String = "",
    onSwitchAccount: (UserAccount) -> Unit = {},
    placeholder: String = ""
) {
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

    val context = LocalContext.current
    val sendOnEnter by remember { SettingsStorage(context.applicationContext) }
        .enterKeyToSendFlow
        .collectAsStateWithLifecycle(initialValue = false)

    val launchOfficialVoiceToText = rememberOfficialVoiceToTextLauncher(
        onInsertText = { dictated ->
            val current = localFieldValue.value
            val replaced = com.juhao.murexide.utils.MentionUtils.replaceRange(
                text = current.text,
                mentions = mentions,
                selection = current.selection,
                replacement = dictated
            )
            localFieldValue.value = TextFieldValue(
                text = replaced.text,
                selection = replaced.selection
            )
            lastEmittedText = replaced.text
            lastEmittedMentions = replaced.mentions
            onTextChange(
                replaced.text,
                replaced.mentions,
                replaced.selection.start,
                replaced.selection.end
            )
        }
    )

    val autocompleteSuggestions = remember(localFieldValue.value, sendType) {
        val field = localFieldValue.value
        CodeAutocompleteEngine.computeSuggestions(
            text = field.text,
            selectionStart = field.selection.start,
            selectionEnd = field.selection.end,
            sendType = sendType
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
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
                val nextSelection = TextRange(nextCursor, nextCursor)
                localFieldValue.value = TextFieldValue(
                    text = replaced.text,
                    selection = nextSelection
                )
                lastEmittedText = replaced.text
                lastEmittedMentions = replaced.mentions
                onTextChange(
                    replaced.text,
                    replaced.mentions,
                    nextCursor,
                    nextCursor
                )
            },
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (accounts.size > 1) {
                AccountQuickAvatarButton(
                    accounts = accounts,
                    activeAccountId = activeAccountId,
                    onSwitchAccount = onSwitchAccount
                )
            }

            val hasText = inputText.isNotEmpty() || isSending

            MessageTextField(
                value = localFieldValue.value,
                mentions = mentions,
                enabled = true,
                textColor = MaterialTheme.colorScheme.onSurface,
                hintColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                textSizeSp = MaterialTheme.typography.bodyLarge.fontSize.value,
                focusRequester = focusRequester,
                hintText = placeholder.ifBlank { placeholderForSendType(sendType) },
                sendType = sendType,
                onValueChange = { new, updatedMentions, insertedText, insertPosition ->
                    localFieldValue.value = new
                    lastEmittedText = new.text
                    lastEmittedMentions = updatedMentions
                    onTextChange(
                        new.text,
                        updatedMentions,
                        new.selection.start,
                        new.selection.end
                    )
                    if (insertedText == "@") onMentionTriggered(insertPosition)
                },
                onFocused = onInputFocused,
                sendOnEnter = sendOnEnter,
                onSendKey = onSendClick,
                minLines = 1,
                maxLines = 5,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp, max = 140.dp)
                    .padding(4.dp)
            )

            AnimatedContent(
                targetState = hasText,
                label = "input_actions"
            ) { hasContent ->
                if (hasContent) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InputFormatSelectorPill(
                            sendType = sendType,
                            limitedMsgType = limitedMsgType,
                            canInsertA2uiTemplate = inputText.isBlank(),
                            onSelectFormat = onSendTypeChange,
                            onInsertA2uiTemplate = {
                                onSendTypeChange("a2ui")
                                val len = A2uiTemplateSnippet.length
                                localFieldValue.value = TextFieldValue(
                                    text = A2uiTemplateSnippet,
                                    selection = TextRange(len, len)
                                )
                                lastEmittedText = A2uiTemplateSnippet
                                lastEmittedMentions = emptyList()
                                onTextChange(A2uiTemplateSnippet, emptyList(), len, len)
                            }
                        )
                        IconButton(onClick = onOpenFullScreen, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = AppIcons.Fullscreen,
                                contentDescription = "全屏编辑",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        FormatSendButton(
                            isSending = isSending,
                            limitedMsgType = limitedMsgType,
                            onSendClick = onSendClick,
                            onCancelSend = onCancelSend,
                            onSendWithType = onSendWithType
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onInstructionClick, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = if (isInstructionPanelVisible) {
                                    AppIcons.Keyboard
                                } else {
                                    AppIcons.Code
                                },
                                contentDescription = if (isInstructionPanelVisible) "切换到键盘" else "指令",
                                tint = if (isInstructionPanelVisible) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (MessageItem.CONTENT_TYPE_STICKER !in limitedMsgType) {
                            IconButton(onClick = onEmojiClick, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = if (isEmojiPanelVisible) {
                                        AppIcons.Keyboard
                                    } else {
                                        AppIcons.Mood
                                    },
                                    contentDescription = if (isEmojiPanelVisible) "切换到键盘" else "表情",
                                    tint = if (isEmojiPanelVisible) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        MoreActionsButton(
                            onAddAlbumClick = onAddAlbumClick,
                            onAddFileClick = onAddFileClick,
                            onVoiceClick = onVoiceClick,
                            onVoiceToTextClick = launchOfficialVoiceToText,
                            limitedMsgType = limitedMsgType
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccountQuickAvatarButton(
    accounts: List<UserAccount>,
    activeAccountId: String,
    onSwitchAccount: (UserAccount) -> Unit
) {
    var showAccountMenu by remember { mutableStateOf(false) }
    val activeAccount = accounts.firstOrNull { it.id == activeAccountId }

    Box {
        IconButton(
            onClick = { showAccountMenu = true },
            modifier = Modifier.size(36.dp)
        ) {
            Avatar(
                url = activeAccount?.avatar.orEmpty(),
                size = 28.dp,
                alwaysCircle = true
            )
        }
        DropdownMenu(
            expanded = showAccountMenu,
            onDismissRequest = { showAccountMenu = false },
            containerColor = MenuDefaults.groupStandardContainerColor,
            shape = MenuDefaults.standaloneGroupShape
        ) {
            accounts.forEachIndexed { index, account ->
                SelectableDropdownMenuItem(
                    shapes = MenuDefaults.itemShape(index, accounts.size),
                    text = { Text(account.username) },
                    leadingIcon = {
                        Avatar(
                            url = account.avatar,
                            size = 24.dp,
                            alwaysCircle = true
                        )
                    },
                    onClick = {
                        showAccountMenu = false
                        onSwitchAccount(account)
                    },
                    selected = account.id == activeAccountId
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FormatSendButton(
    isSending: Boolean,
    limitedMsgType: List<Int>,
    onSendClick: () -> Unit,
    onCancelSend: () -> Unit,
    onSendWithType: (String) -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    var showFormatPicker by remember { mutableStateOf(false) }
    var selectedType by remember { mutableStateOf<String?>(null) }
    var dragOrigin by remember { mutableStateOf(Offset.Zero) }

    val currentIsSending by rememberUpdatedState(isSending)
    val currentOnSendClick by rememberUpdatedState(onSendClick)
    val currentOnCancelSend by rememberUpdatedState(onCancelSend)
    val currentOnSendWithType by rememberUpdatedState(onSendWithType)

    LaunchedEffect(isSending) {
        if (isSending) {
            isPressed = false
            showFormatPicker = false
            selectedType = null
        }
    }
    val hapticFeedback = LocalHapticFeedback.current
    val density = LocalDensity.current
    val optionWidthPx = with(density) { SendFormatOptionWidth.toPx() }
    val pickerOffsetPx = with(density) {
        (SendFormatPickerHeight + SendFormatPickerGap).roundToPx()
    }

    fun isFormatAllowed(type: String?): Boolean {
        if (type == null) return true
        val ct = sendTypeToContentType(type) ?: return true
        return ct !in limitedMsgType
    }

    val selectableIndices = remember(limitedMsgType) {
        SendFormatOptions.indices.filter { i ->
            isFormatAllowed(SendFormatOptions[i].type)
        }
    }

    val defaultType = remember(limitedMsgType) {
        SendFormatOptions.firstOrNull {
            it.type == "markdown" && isFormatAllowed(it.type)
        }?.type ?: SendFormatOptions.firstOrNull {
            it.type != null && isFormatAllowed(it.type)
        }?.type
    }

    Box(
        modifier = Modifier
            .size(36.dp)
            .focusProperties { canFocus = false },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(SendButtonVisualSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .semantics {
                    role = Role.Button
                    contentDescription = if (isSending) "取消发送" else "发送"
                    stateDescription = if (!isSending) {
                        "长按并滑动可取消或选择消息格式"
                    } else {
                        "发送中，点击取消"
                    }
                    onClick(label = if (isSending) "取消发送" else "发送") {
                        if (isSending) onCancelSend() else onSendClick()
                        true
                    }
                    customActions = if (!isSending) {
                        SendFormatOptions.mapNotNull { option ->
                            val type = option.type ?: return@mapNotNull null
                            if (!isFormatAllowed(type)) return@mapNotNull null
                            CustomAccessibilityAction(
                                label = "以${option.label}格式发送",
                                action = {
                                    onSendWithType(type)
                                    true
                                }
                            )
                        }
                    } else {
                        emptyList()
                    }
                }
                .pointerInput(isSending) {
                    detectTapGestures(
                        onPress = {
                            if (!currentIsSending) {
                                isPressed = true
                                val released = tryAwaitRelease()
                                isPressed = false

                                if (showFormatPicker) {
                                    val formatToSend = selectedType
                                    showFormatPicker = false
                                    if (released && !currentIsSending && formatToSend != null) {
                                        currentOnSendWithType(formatToSend)
                                    }
                                }
                            }
                        },
                        onTap = {
                            if (currentIsSending) currentOnCancelSend() else currentOnSendClick()
                        },
                        onLongPress = { pressPosition ->
                            if (!currentIsSending) {
                                selectedType = defaultType
                                dragOrigin = pressPosition
                                showFormatPicker = true
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    )
                }
                .pointerInput(optionWidthPx, selectableIndices) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (currentIsSending || !showFormatPicker) continue

                            val pointer = event.changes.firstOrNull { it.pressed } ?: continue
                            val rawIndex = sendFormatOptionIndex(
                                horizontalDrag = pointer.position.x - dragOrigin.x,
                                initialIndex = SendFormatOptions.lastIndex,
                                optionWidth = optionWidthPx,
                                optionCount = SendFormatOptions.size
                            )
                            val optionIndex = selectableIndices.minByOrNull { abs(it - rawIndex) }
                                ?: continue
                            val nextType = SendFormatOptions[optionIndex].type
                            if (nextType != selectedType) {
                                selectedType = nextType
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (isSending) {
                AppLoadingIndicator(
                    modifier = Modifier
                        .size(SendButtonVisualSize - 6.dp)
                        .clearAndSetSemantics { },
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    strokeWidth = 2.dp,
                    style = LoadingIndicatorStyle.CIRCULAR
                )
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                AutoMirroredIcon(
                    AppIcons.Send,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (showFormatPicker && !isSending) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(x = 0, y = -pickerOffsetPx),
                onDismissRequest = {
                    showFormatPicker = false
                },
                properties = PopupProperties(
                    focusable = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false
                )
            ) {
                Surface(
                    modifier = Modifier
                        .width(SendFormatOptionWidth * SendFormatOptions.size)
                        .heightIn(min = SendFormatPickerHeight, max = SendFormatPickerHeight)
                        .clearAndSetSemantics { },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 3.dp,
                    shadowElevation = 8.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SendFormatOptions.forEach { option ->
                            val allowed = isFormatAllowed(option.type)
                            val selected = allowed && option.type == selectedType
                            Box(
                                modifier = Modifier
                                    .width(SendFormatOptionWidth)
                                    .fillMaxHeight()
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            Color.Transparent
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                val iconTint = if (allowed) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                }
                                if (option.type == null) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    FormatOptionIcon(
                                        type = option.type,
                                        tint = iconTint,
                                        modifier = Modifier.size(16.dp)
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InputFormatSelectorPill(
    sendType: String,
    limitedMsgType: List<Int>,
    canInsertA2uiTemplate: Boolean,
    onSelectFormat: (String) -> Unit,
    onInsertA2uiTemplate: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val activeMeta = composerFormatMeta(sendType)
    val isRichFormat = sendType != "text"

    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(36.dp)
        ) {
            FormatOptionIcon(
                type = activeMeta.type,
                tint = if (isRichFormat) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MenuDefaults.groupStandardContainerColor,
            shape = MenuDefaults.standaloneGroupShape
        ) {
            val showA2uiTemplate = canInsertA2uiTemplate && MessageItem.CONTENT_TYPE_A2UI !in limitedMsgType
            val totalCount = ComposerFormatMetas.size + (if (showA2uiTemplate) 1 else 0) + 1
            ComposerFormatMetas.forEachIndexed { index, meta ->
                val allowed = meta.contentType == null || meta.contentType !in limitedMsgType
                SelectableDropdownMenuItem(
                    shapes = MenuDefaults.itemShape(index, totalCount),
                    selected = sendType == meta.type,
                    enabled = allowed,
                    text = { Text(meta.menuLabel) },
                    leadingIcon = {
                        FormatOptionIcon(
                            type = meta.type,
                            tint = if (allowed) {
                                LocalContentColor.current
                            } else {
                                LocalContentColor.current.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelectFormat(meta.type)
                    }
                )
            }
            if (showA2uiTemplate) {
                DropdownMenuItem(
                    text = { Text("插入 A2UI 示例模板") },
                    leadingIcon = {
                        Icon(
                            imageVector = AppIcons.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        expanded = false
                        onInsertA2uiTemplate()
                    }
                )
            }
        }
    }
}

@Composable
private fun MoreActionsButton(
    onAddAlbumClick: () -> Unit,
    onAddFileClick: () -> Unit,
    onVoiceClick: () -> Unit = {},
    onVoiceToTextClick: () -> Unit = {},
    limitedMsgType: List<Int> = emptyList()
) {
    var showMenu by remember { mutableStateOf(false) }

    Box {
        IconButton(
            onClick = { showMenu = true },
            modifier = Modifier.size(36.dp)
        ) {
            AnimatedContent(
                targetState = showMenu,
                transitionSpec = {
                    fadeIn(animationSpec = tween(180)) togetherWith
                            fadeOut(animationSpec = tween(180))
                },
                label = "more_actions_icon"
            ) { expanded ->
                Icon(
                    imageVector = if (expanded) AppIcons.Close else AppIcons.Add,
                    contentDescription = if (expanded) "关闭更多菜单" else "更多",
                    tint = if (expanded) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
            shape = MenuDefaults.standaloneGroupShape
        ) {
            DropdownMenuItem(
                text = { Text("相册") },
                onClick = {
                    showMenu = false
                    onAddAlbumClick()
                },
                leadingIcon = {
                    Icon(AppIcons.Image, contentDescription = null)
                },
                enabled = MessageItem.CONTENT_TYPE_IMAGE !in limitedMsgType &&
                        MessageItem.CONTENT_TYPE_VIDEO !in limitedMsgType
            )
            DropdownMenuItem(
                text = { Text("文件") },
                onClick = {
                    showMenu = false
                    onAddFileClick()
                },
                leadingIcon = {
                    Icon(AppIcons.AttachFile, contentDescription = null)
                },
                enabled = MessageItem.CONTENT_TYPE_FILE !in limitedMsgType
            )
            DropdownMenuItem(
                text = { Text("语音") },
                onClick = {
                    showMenu = false
                    onVoiceClick()
                },
                leadingIcon = {
                    Icon(AppIcons.Mic, contentDescription = null)
                },
                enabled = MessageItem.CONTENT_TYPE_AUDIO !in limitedMsgType
            )
            DropdownMenuItem(
                text = { Text("语音转文字") },
                onClick = {
                    showMenu = false
                    onVoiceToTextClick()
                },
                leadingIcon = {
                    Icon(AppIcons.GraphicEq, contentDescription = null)
                }
            )
        }
    }
}
