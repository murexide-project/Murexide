package com.juhao.murexide.ui.chat.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.juhao.murexide.data.MentionToken
import com.juhao.murexide.ui.components.CodeSyntaxHighlighter
import com.juhao.murexide.ui.theme.UiState
import com.juhao.murexide.utils.MentionUtils

@Composable
internal fun MessageTextField(
    value: TextFieldValue,
    mentions: List<MentionToken>,
    enabled: Boolean,
    textColor: Color,
    hintColor: Color,
    textSizeSp: Float,
    focusRequester: FocusRequester,
    hintText: String = "输入消息...",
    sendType: String = "text",
    onValueChange: (
        value: TextFieldValue,
        mentions: List<MentionToken>,
        insertedText: String,
        insertPosition: Int
    ) -> Unit,
    onFocused: () -> Unit,
    sendOnEnter: Boolean = false,
    onSendKey: () -> Unit = {},
    minLines: Int = 1,
    maxLines: Int = 5,
    useMonospaceFont: Boolean = false,
    contentAlignment: Alignment = Alignment.CenterStart,
    modifier: Modifier = Modifier
) {
    val cursorColor = MaterialTheme.colorScheme.primary
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val highlightEnabled by UiState.codeHighlightEnabled

    var displayValue by remember { mutableStateOf(value) }
    var committedValue by remember { mutableStateOf(value) }
    var committedMentions by remember { mutableStateOf(mentions) }
    val textFieldState = rememberTextFieldState(
        initialText = displayValue.text,
        initialSelection = displayValue.selection
    )
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnSendKey by rememberUpdatedState(onSendKey)

    LaunchedEffect(value) {
        if (displayValue != value) {
            displayValue = value
        }
        if (value.composition == null &&
            (committedValue != value || committedMentions != mentions)
        ) {
            committedValue = value
            committedMentions = mentions
        }
    }

    LaunchedEffect(displayValue) {
        if (
            textFieldState.text.toString() != displayValue.text ||
            textFieldState.selection != displayValue.selection
        ) {
            textFieldState.edit {
                replace(0, length, displayValue.text)
                selection = displayValue.selection
            }
        }
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow {
            TextFieldValue(
                text = textFieldState.text.toString(),
                selection = textFieldState.selection,
                composition = textFieldState.composition
            )
        }.collect { newValue ->
            if (newValue == displayValue) return@collect
            val composing = newValue.composition != null
            if (composing) {
                displayValue = newValue
                currentOnValueChange(newValue, committedMentions, "", newValue.selection.start)
            } else {
                val textEdit = computeTextEdit(committedValue, newValue)
                val newlineSend = sendOnEnter &&
                    textEdit != null &&
                    textEdit.beforeCount == 0 &&
                    textEdit.afterCount == 1 &&
                    newValue.text.substring(textEdit.start, textEdit.start + 1) == "\n"
                if (newlineSend) {
                    displayValue = committedValue
                    textFieldState.edit {
                        replace(0, length, committedValue.text)
                        selection = committedValue.selection
                    }
                    currentOnSendKey()
                } else {
                    val assistedValue = CodeAutocompleteEngine.applySmartCodeTyping(
                        oldValue = committedValue,
                        newValue = newValue,
                        sendType = sendType,
                        hasMentions = committedMentions.isNotEmpty()
                    )
                    val effectiveEdit = if (assistedValue === newValue) {
                        textEdit
                    } else {
                        computeTextEdit(committedValue, assistedValue)
                    }
                    val result = if (effectiveEdit != null) {
                        MentionUtils.processEdit(
                            old = committedValue,
                            new = assistedValue,
                            mentions = committedMentions,
                            textEdit = effectiveEdit
                        )
                    } else {
                        MentionUtils.processEdit(
                            old = committedValue,
                            new = assistedValue,
                            mentions = committedMentions
                        )
                    }
                    displayValue = result.value
                    committedValue = result.value
                    committedMentions = result.mentions
                    if (
                        textFieldState.text.toString() != result.value.text ||
                        textFieldState.selection != result.value.selection
                    ) {
                        textFieldState.edit {
                            replace(0, length, result.value.text)
                            selection = result.value.selection
                        }
                    }
                    currentOnValueChange(
                        result.value,
                        result.mentions,
                        result.insertedText,
                        result.insertPos
                    )
                }
            }
        }
    }

    val syntaxOutputTransformation = remember(
        sendType,
        committedMentions,
        isDarkTheme,
        highlightEnabled,
        cursorColor
    ) {
        val activeHighlight = highlightEnabled || committedMentions.isNotEmpty()
        if (!activeHighlight) {
            OutputTransformation { }
        } else {
            OutputTransformation {
                val raw = asCharSequence().toString()
                val needsTransform = committedMentions.isNotEmpty() || (
                    highlightEnabled && (
                        sendType == "html" ||
                            sendType == "a2ui" ||
                            sendType == "markdown" ||
                            raw.contains("```")
                        )
                    )
                if (needsTransform && raw.isNotEmpty()) {
                    val highlighted = CodeSyntaxHighlighter.highlightComposerText(
                        text = raw,
                        sendType = sendType,
                        mentions = committedMentions,
                        isDark = isDarkTheme,
                        highlightEnabled = highlightEnabled,
                        mentionColor = cursorColor
                    )
                    highlighted.spanStyles.forEach { range ->
                        addStyle(range.item, range.start, range.end)
                    }
                }
            }
        }
    }

    BasicTextField(
        state = textFieldState,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                if (
                    sendOnEnter &&
                    event.type == KeyEventType.KeyDown &&
                    event.key == Key.Enter &&
                    !event.isShiftPressed &&
                    !event.isCtrlPressed &&
                    !event.isMetaPressed &&
                    !event.isAltPressed
                ) {
                    onSendKey()
                    true
                } else {
                    false
                }
            },
        enabled = enabled,
        textStyle = TextStyle(
            color = textColor,
            fontSize = textSizeSp.sp,
            lineHeight = (textSizeSp * 1.48).sp,
            fontFamily = if (useMonospaceFont) FontFamily.Monospace else FontFamily.Default
        ),
        outputTransformation = syntaxOutputTransformation,
        cursorBrush = SolidColor(cursorColor),
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.None,
            keyboardType = KeyboardType.Text,
            capitalization = if (useMonospaceFont) {
                KeyboardCapitalization.None
            } else {
                KeyboardCapitalization.Sentences
            }
        ),
        lineLimits = TextFieldLineLimits.MultiLine(minLines, maxLines),
        decorator = TextFieldDecorator { innerTextField ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = contentAlignment
            ) {
                if (textFieldState.text.isEmpty()) {
                    Text(
                        text = hintText,
                        color = hintColor,
                        fontSize = textSizeSp.sp,
                        fontFamily = if (useMonospaceFont) FontFamily.Monospace else FontFamily.Default,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                innerTextField()
            }
        }
    )
}

private fun computeTextEdit(
    old: TextFieldValue,
    new: TextFieldValue
): MentionUtils.TextEdit? {
    val oldText = old.text
    val newText = new.text
    if (oldText == newText) return null

    val prefixLength = oldText.commonPrefixWith(newText).length
    var suffixLength = 0
    val maxSuffixLength = minOf(
        oldText.length - prefixLength,
        newText.length - prefixLength
    )
    while (
        suffixLength < maxSuffixLength &&
        oldText[oldText.lastIndex - suffixLength] == newText[newText.lastIndex - suffixLength]
    ) {
        suffixLength++
    }

    return MentionUtils.TextEdit(
        start = prefixLength,
        beforeCount = oldText.length - prefixLength - suffixLength,
        afterCount = newText.length - prefixLength - suffixLength
    )
}
